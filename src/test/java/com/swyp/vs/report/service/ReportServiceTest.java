package com.swyp.vs.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportTargetType;
import com.swyp.vs.report.exception.ReportErrorCode;
import com.swyp.vs.report.service.ReportService.ReportResult;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 동시 신고에서 행 잠금을 확인하려고 테스트 트랜잭션 없이 실제로 커밋한다. 사연마다 새로 만들어 테스트끼리 섞이지 않는다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReportServiceTest {

    private static final int THREADS = 10;

    @Autowired
    private ReportService service;

    @Autowired
    private PollRepository polls;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private AlertNotifier notifier;

    private final List<Long> memberIds = new ArrayList<>();
    private final List<Long> deviceIds = new ArrayList<>();
    private final List<Long> pollIds = new ArrayList<>();
    private final List<Long> opinionIds = new ArrayList<>();
    private long pollId;
    private String slug;

    /** 신고와 검토는 FK가 없어 직접 지운다. 커밋한 데이터를 지워 고정 id로 기기를 넣는 다른 테스트와 겹치지 않게 한다. */
    @AfterEach
    void tearDown() {
        opinionIds.forEach(id -> {
            jdbc.update("DELETE FROM report WHERE target_type = 'OPINION' AND target_id = ?", id);
            jdbc.update("DELETE FROM review WHERE target_type = 'OPINION' AND target_id = ?", id);
        });
        pollIds.forEach(id -> {
            jdbc.update("DELETE FROM report WHERE target_type = 'POLL' AND target_id = ?", id);
            jdbc.update("DELETE FROM review WHERE target_type = 'POLL' AND target_id = ?", id);
            jdbc.update("DELETE FROM poll WHERE id = ?", id);
        });
        memberIds.forEach(id -> jdbc.update("DELETE FROM member WHERE id = ?", id));
        deviceIds.forEach(id -> jdbc.update("DELETE FROM device WHERE id = ?", id));
    }

    @BeforeEach
    void setUp() {
        Poll poll = createPoll();
        pollId = poll.getId();
        slug = poll.getSlug();
    }

    @Test
    void 새_신고는_저장하고_검토를_만든다() {
        ReportResult result = report(null, insertDevice(), ReportReason.HATE_SPEECH);

        assertThat(result.created()).isTrue();
        assertThat(result.response().targetType()).isEqualTo(ReportTargetType.POLL);
        assertThat(result.response().targetId()).isEqualTo(slug);
        assertThat(result.response().reportedAt()).isNotNull();
        assertThat(countReports()).isEqualTo(1);
        assertThat(countPendingReviews()).isEqualTo(1);
        assertThat(visibility()).isEqualTo("PUBLIC");
        verify(notifier, timeout(3000)).send("[신고 접수] 대상=POLL, id=" + slug + ", 사유=HATE_SPEECH");
        verify(notifier, after(500).never()).send(startsWith("[신고 숨김]"));
    }

    @Test
    void 반복_신고는_알리지_않는다() {
        long device = insertDevice();
        report(null, device, ReportReason.HATE_SPEECH);
        report(null, device, ReportReason.HATE_SPEECH);

        verify(notifier, after(1000).times(1)).send(startsWith("[신고 접수]"));
    }

    @Test
    void 같은_기기의_반복_신고는_저장하지_않고_처음_접수_결과를_돌려준다() {
        long device = insertDevice();
        ReportResult first = report(null, device, ReportReason.HATE_SPEECH);

        ReportResult again = report(null, device, ReportReason.PROHIBITED_TOPIC);

        assertThat(again.created()).isFalse();
        assertThat(again.response().reportedAt()).isEqualTo(first.response().reportedAt());
        assertThat(countReports()).isEqualTo(1);
    }

    @Test
    void 같은_회원은_다른_기기에서_다시_신고해도_한_번으로_센다() {
        long member = insertMember();
        report(member, insertDevice(), ReportReason.HATE_SPEECH);

        ReportResult again = report(member, insertDevice(), ReportReason.HATE_SPEECH);

        assertThat(again.created()).isFalse();
        assertThat(countReports()).isEqualTo(1);
    }

    @Test
    void 검토가_진행_중이면_새로_만들지_않는다() {
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        report(null, insertDevice(), ReportReason.PROHIBITED_TOPIC);

        assertThat(countPendingReviews()).isEqualTo(1);
    }

    @Test
    void 신고가_두_건이면_숨기지_않는다() {
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        report(null, insertDevice(), ReportReason.PRIVACY_EXPOSURE);

        assertThat(visibility()).isEqualTo("PUBLIC");
    }

    @Test
    void 사유와_관계없이_세_건이_쌓이면_숨긴다() {
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        report(null, insertDevice(), ReportReason.PRIVACY_EXPOSURE);
        report(insertMember(), insertDevice(), ReportReason.MEANINGLESS_CONTENT);

        assertThat(visibility()).isEqualTo("HIDDEN");
        verify(notifier, timeout(3000))
                .send(argThat(message -> message.startsWith("[신고 숨김] 대상=POLL, id=" + slug + ", 원인=신고 누적, 사유별=")
                        && message.contains("HATE_SPEECH 1")
                        && message.contains("PRIVACY_EXPOSURE 1")
                        && message.contains("MEANINGLESS_CONTENT 1")));
    }

    @Test
    void 로그인_사용자의_권리침해_신고는_한_건으로도_숨기고_우선_알린다() {
        report(insertMember(), insertDevice(), ReportReason.RIGHTS_VIOLATION);

        assertThat(visibility()).isEqualTo("HIDDEN");
        verify(notifier, timeout(3000)).send("[우선][신고 접수] 대상=POLL, id=" + slug + ", 사유=RIGHTS_VIOLATION");
        verify(notifier, timeout(3000))
                .send("[신고 숨김] 대상=POLL, id=" + slug + ", 원인=로그인 권리침해 신고, 사유별=RIGHTS_VIOLATION 1");
    }

    @Test
    void 비로그인_권리침해_신고는_일반_신고처럼_센다() {
        report(null, insertDevice(), ReportReason.RIGHTS_VIOLATION);

        assertThat(visibility()).isEqualTo("PUBLIC");
    }

    @Test
    void 마지막_운영자_결정_이전의_신고는_세지_않는다() {
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        // 운영자가 복원한 것으로 둔다. 결정 시각은 앞선 신고 바로 뒤다.
        jdbc.update("""
                UPDATE review
                SET decision = 'RESTORE',
                    decided_at = (SELECT MAX(created_at) FROM report WHERE target_type = 'POLL' AND target_id = ?)
                                 + INTERVAL 1 MICROSECOND
                WHERE target_type = 'POLL' AND target_id = ?
                """, pollId, pollId);
        sleepPastDecision();

        report(null, insertDevice(), ReportReason.HATE_SPEECH);

        assertThat(visibility()).isEqualTo("PUBLIC");
        assertThat(countPendingReviews()).isEqualTo(1);
    }

    @Test
    void 공개되지_않은_사연은_신고하지_않는다() {
        long device = insertDevice();

        assertError(
                () -> service.report(null, device, ReportTargetType.POLL, "missing", ReportReason.HATE_SPEECH),
                ReportErrorCode.REPORT_TARGET_NOT_FOUND);

        jdbc.update("UPDATE poll SET visibility = 'HIDDEN' WHERE id = ?", pollId);
        assertError(() -> report(null, device, ReportReason.HATE_SPEECH), ReportErrorCode.REPORT_TARGET_NOT_FOUND);

        jdbc.update("UPDATE poll SET visibility = 'DELETED', deleted_at = NOW(6) WHERE id = ?", pollId);
        assertError(() -> report(null, device, ReportReason.HATE_SPEECH), ReportErrorCode.REPORT_TARGET_NOT_FOUND);
        assertThat(countReports()).isZero();
    }

    @Test
    void 로그인_권리침해_신고를_다시_보내면_숨김_뒤에도_처음_결과를_200으로_돌려준다() {
        long member = insertMember();
        long device = insertDevice();
        ReportResult first = report(member, device, ReportReason.RIGHTS_VIOLATION);

        ReportResult again = report(member, device, ReportReason.RIGHTS_VIOLATION);

        assertThat(visibility()).isEqualTo("HIDDEN");
        assertThat(again.created()).isFalse();
        assertThat(again.response()).isEqualTo(first.response());
    }

    @Test
    void 숨김을_일으킨_세_번째_신고자가_다시_보내도_200이다() {
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        report(null, insertDevice(), ReportReason.HATE_SPEECH);
        long third = insertDevice();
        ReportResult first = report(null, third, ReportReason.HATE_SPEECH);

        ReportResult again = report(null, third, ReportReason.HATE_SPEECH);

        assertThat(visibility()).isEqualTo("HIDDEN");
        assertThat(again.created()).isFalse();
        assertThat(again.response()).isEqualTo(first.response());
    }

    @Test
    void 숨긴_사연에_새_기기가_신고하면_404다() {
        report(insertMember(), insertDevice(), ReportReason.RIGHTS_VIOLATION);

        assertError(
                () -> report(null, insertDevice(), ReportReason.HATE_SPEECH), ReportErrorCode.REPORT_TARGET_NOT_FOUND);
        assertThat(countReports()).isEqualTo(1);
    }

    @Test
    void 삭제된_사연도_이미_신고한_기기는_200이다() {
        long device = insertDevice();
        report(null, device, ReportReason.HATE_SPEECH);
        jdbc.update("UPDATE poll SET visibility = 'DELETED', deleted_at = NOW(6) WHERE id = ?", pollId);

        assertThat(report(null, device, ReportReason.HATE_SPEECH).created()).isFalse();
    }

    @Test
    void 기타_의견_신고는_저장하고_의견_검토를_만든다() {
        Opinion opinion = insertOpinion();

        ReportResult result = reportOpinion(opinion, insertDevice(), ReportReason.SPAM);

        assertThat(result.created()).isTrue();
        assertThat(result.response().targetType()).isEqualTo(ReportTargetType.OPINION);
        assertThat(result.response().targetId()).isEqualTo(opinion.publicId());
        assertThat(countReports("OPINION", opinion.id())).isEqualTo(1);
        assertThat(countPendingReviews("OPINION", opinion.id())).isEqualTo(1);
        assertThat(opinionVisibility(opinion)).isEqualTo("PUBLIC");
        assertThat(visibility()).isEqualTo("PUBLIC");
        verify(notifier, timeout(3000)).send("[신고 접수] 대상=OPINION, id=" + opinion.publicId() + ", 사유=SPAM");
    }

    @Test
    void 기타_의견은_세_건이_쌓이면_숨기고_사연은_그대로_둔다() {
        Opinion opinion = insertOpinion();
        reportOpinion(opinion, insertDevice(), ReportReason.SPAM);
        reportOpinion(opinion, insertDevice(), ReportReason.OFF_TOPIC);
        reportOpinion(opinion, insertDevice(), ReportReason.ABUSIVE_LANGUAGE);

        assertThat(opinionVisibility(opinion)).isEqualTo("HIDDEN");
        assertThat(visibility()).isEqualTo("PUBLIC");
        verify(notifier, timeout(3000))
                .send(argThat(
                        message -> message.startsWith("[신고 숨김] 대상=OPINION, id=" + opinion.publicId() + ", 원인=신고 누적")
                                && message.contains("SPAM 1")
                                && message.contains("OFF_TOPIC 1")
                                && message.contains("ABUSIVE_LANGUAGE 1")));
    }

    @Test
    void 없거나_공개되지_않은_기타_의견은_새로_신고하지_않는다() {
        Opinion opinion = insertOpinion();
        long reported = insertDevice();
        reportOpinion(opinion, reported, ReportReason.SPAM);
        jdbc.update("UPDATE other_opinion SET visibility = 'HIDDEN' WHERE vote_id = ?", opinion.id());
        long device = insertDevice();

        assertError(
                () -> service.report(null, device, ReportTargetType.OPINION, "missing", ReportReason.SPAM),
                ReportErrorCode.REPORT_TARGET_NOT_FOUND);
        assertError(() -> reportOpinion(opinion, device, ReportReason.SPAM), ReportErrorCode.REPORT_TARGET_NOT_FOUND);
        assertThat(reportOpinion(opinion, reported, ReportReason.SPAM).created())
                .isFalse();
        assertThat(countReports("OPINION", opinion.id())).isEqualTo(1);
    }

    @Test
    void 기타_의견에_권리침해_사유는_400이다() {
        Opinion opinion = insertOpinion();
        long member = insertMember();
        long device = insertDevice();

        assertError(
                () -> reportOpinion(opinion, member, device, ReportReason.RIGHTS_VIOLATION),
                CommonErrorCode.COMMON_VALIDATION_FAILED);
    }

    @Test
    void 대상_유형에_맞지_않는_사유는_400이다() {
        long device = insertDevice();

        assertError(() -> report(null, device, ReportReason.SPAM), CommonErrorCode.COMMON_VALIDATION_FAILED);
    }

    @Test
    void 여러_기기가_동시에_신고해도_세_건까지만_접수하고_한_번만_숨긴다() throws Exception {
        List<Long> devices = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            devices.add(insertDevice());
        }
        var next = new AtomicInteger();

        List<Outcome> outcomes =
                runConcurrently(() -> report(null, devices.get(next.getAndIncrement()), ReportReason.HATE_SPEECH));

        // 세 번째 신고가 숨긴 뒤에 잠금을 얻은 요청은 공개 상태가 아니어서 404다.
        assertThat(outcomes).filteredOn(Outcome::created).hasSize(3);
        assertThat(outcomes)
                .filteredOn(outcome -> outcome.error() == ReportErrorCode.REPORT_TARGET_NOT_FOUND)
                .hasSize(THREADS - 3);
        assertThat(countReports()).isEqualTo(3);
        assertThat(countPendingReviews()).isEqualTo(1);
        assertThat(visibility()).isEqualTo("HIDDEN");
        verify(notifier, after(2000).times(1)).send(startsWith("[신고 숨김]"));
        verify(notifier, times(3)).send(startsWith("[신고 접수]"));
    }

    /** 동시성 : 같은 기타 의견에 여러 기기가 동시에 신고해도 의견 행 잠금으로 세 건까지만 접수하고 숨김과 알림은 한 번이다. */
    @Test
    void 여러_기기가_같은_기타_의견을_동시에_신고해도_세_건까지만_접수하고_한_번만_숨긴다() throws Exception {
        Opinion opinion = insertOpinion();
        List<Long> devices = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            devices.add(insertDevice());
        }
        var next = new AtomicInteger();

        List<Outcome> outcomes =
                runConcurrently(() -> reportOpinion(opinion, devices.get(next.getAndIncrement()), ReportReason.SPAM));

        assertThat(outcomes).filteredOn(Outcome::created).hasSize(3);
        assertThat(outcomes)
                .filteredOn(outcome -> outcome.error() == ReportErrorCode.REPORT_TARGET_NOT_FOUND)
                .hasSize(THREADS - 3);
        assertThat(countReports("OPINION", opinion.id())).isEqualTo(3);
        assertThat(countPendingReviews("OPINION", opinion.id())).isEqualTo(1);
        assertThat(opinionVisibility(opinion)).isEqualTo("HIDDEN");
        verify(notifier, after(2000).times(1)).send(startsWith("[신고 숨김]"));
    }

    @Test
    void 같은_기기가_동시에_신고해도_한_건만_저장한다() throws Exception {
        long device = insertDevice();

        List<Outcome> outcomes = runConcurrently(() -> report(null, device, ReportReason.HATE_SPEECH));

        assertThat(outcomes).filteredOn(Outcome::created).hasSize(1);
        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
        assertThat(countReports()).isEqualTo(1);
        assertThat(countPendingReviews()).isEqualTo(1);
    }

    private ReportResult report(Long memberId, long deviceId, ReportReason reason) {
        return service.report(memberId, deviceId, ReportTargetType.POLL, slug, reason);
    }

    private ReportResult reportOpinion(Opinion opinion, long deviceId, ReportReason reason) {
        return reportOpinion(opinion, null, deviceId, reason);
    }

    private ReportResult reportOpinion(Opinion opinion, Long memberId, long deviceId, ReportReason reason) {
        return service.report(memberId, deviceId, ReportTargetType.OPINION, opinion.publicId(), reason);
    }

    private record Opinion(long id, String publicId) {}

    /** 사연에 투표 하나와 그 투표의 기타 의견을 넣는다. 사연을 지우면 함께 지워진다. */
    private Opinion insertOpinion() {
        long device = insertDevice();
        long voteId = insert(
                "INSERT INTO vote (device_id, poll_id, decision_value, input_mode) VALUES (?, ?, 10, 'BUTTON')",
                device,
                pollId);
        String publicId = UUID.randomUUID().toString().replace("-", "").substring(0, 22);
        jdbc.update("""
            INSERT INTO other_opinion
                (vote_id, public_id, device_id,
                 body, poll_id, juror_number)
            VALUES (?, ?, ?, '의견', ?, ?)
            """, voteId, publicId, device, pollId, voteId);
        opinionIds.add(voteId);
        return new Opinion(voteId, publicId);
    }

    private String opinionVisibility(Opinion opinion) {
        return jdbc.queryForObject(
                "SELECT visibility FROM other_opinion WHERE vote_id = ?", String.class, opinion.id());
    }

    private record Outcome(boolean created, ErrorCode error) {}

    /** 모든 스레드를 준비시킨 뒤 한꺼번에 시작한다. 업무 예외는 결과로 모으고, 그 밖의 예외는 테스트를 실패시킨다. */
    private static List<Outcome> runConcurrently(Callable<ReportResult> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Outcome>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(THREADS)) {
            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new AssertionError("동시 요청 시작 대기 시간 초과");
                    }
                    try {
                        return new Outcome(task.call().created(), null);
                    } catch (BusinessException e) {
                        return new Outcome(false, e.getErrorCode());
                    }
                }));
            }
            try {
                assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> result : results) {
                try {
                    outcomes.add(result.get(60, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    throw new AssertionError("동시 신고 중 예상하지 못한 예외", e.getCause());
                }
            }
            return outcomes;
        }
    }

    private Poll createPoll() {
        Poll poll = polls.save(Poll.create(
                insertMember(),
                null,
                "점심 메뉴",
                Category.DAILY,
                JudgeType.BINARY,
                "짜장면",
                "짬뽕",
                "",
                PollDuration.HOURS_24,
                Instant.now().minus(Duration.ofHours(1))));
        pollIds.add(poll.getId());
        return poll;
    }

    private String visibility() {
        return jdbc.queryForObject("SELECT visibility FROM poll WHERE id = ?", String.class, pollId);
    }

    private long countReports() {
        return countReports("POLL", pollId);
    }

    private long countReports(String targetType, long targetId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM report WHERE target_type = ? AND target_id = ?",
                Long.class,
                targetType,
                targetId);
    }

    private long countPendingReviews() {
        return countPendingReviews("POLL", pollId);
    }

    private long countPendingReviews(String targetType, long targetId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM review WHERE target_type = ? AND target_id = ? AND decided_at IS NULL",
                Long.class,
                targetType,
                targetId);
    }

    /** 다음 신고 시각이 결정 시각보다 확실히 뒤가 되도록 조금 기다린다. */
    private static void sleepPastDecision() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private long insertDevice() {
        long id = insert(
                "INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))",
                UUID.randomUUID().toString());
        deviceIds.add(id);
        return id;
    }

    /** 기본 레벨과 이미지는 V10 시드를 쓴다. 닉네임은 겹치지 않게 임의로 만든다. */
    private long insertMember() {
        long device = insertDevice();
        String name = UUID.randomUUID().toString().substring(0, 12);
        long id = insert("""
                INSERT INTO member (kakao_subject, nickname, device_id, level_id)
                SELECT ?, ?, ?, (SELECT id FROM level WHERE level_number = 1)
                """, name, name, device);
        memberIds.add(id);
        return id;
    }

    private long insert(String sql, Object... args) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(
                connection -> {
                    PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                    for (int i = 0; i < args.length; i++) {
                        statement.setObject(i + 1, args[i]);
                    }
                    return statement;
                },
                keys);
        return keys.getKey().longValue();
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
