package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.VoteSubmissionService;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 동시성 : 수정이 AI 검사를 기다리는 동안 DB 연결과 사연 잠금을 쥐지 않는다. 쥐면 동시 수정이 연결 풀 크기에 닿을 때 전체가 멈춘다.
 * 검사기를 바꾸면 이 문제가 드러나지 않으므로 외부 AI 클라이언트만 바꾸고, 풀을 작게 줄여 재현한다.
 */
@SpringBootTest(
        properties = {
            "spring.datasource.hikari.maximum-pool-size=" + PollEditAiWaitTest.POOL_SIZE,
            "spring.datasource.hikari.connection-timeout=3000"
        })
@Import(TestcontainersConfiguration.class)
class PollEditAiWaitTest {

    static final int POOL_SIZE = 3;

    private static final long AUTHOR = AiMemberFixture.ID;
    private static final String VERDICT = "{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}";
    private static final String MEANINGFUL = "{\"meaningless\":false}";
    private static final List<ReasonOptionInput> REASONS = List.of(new ReasonOptionInput(Side.A, "새 이유", false));

    @Autowired
    private PollEditService service;

    @Autowired
    private PollDeleteService deleteService;

    @Autowired
    private VoteSubmissionService voteService;

    @Autowired
    private MemberQuery members;

    @Autowired
    private PollRepository polls;

    @Autowired
    private ReasonOptionRepository reasons;

    @Autowired
    private AiVerdictRepository verdicts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ThreadPoolTaskExecutor applicationTaskExecutor;

    @MockitoBean
    private AiTextClient client;

    private final List<Long> pollIds = new ArrayList<>();
    private final List<Long> deviceIds = new ArrayList<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newCachedThreadPool();

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
        when(client.model()).thenReturn("test-model");
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        release.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        awaitAsyncIdle();
        pollIds.forEach(id -> jdbc.update("delete from review where target_type = 'POLL' and target_id = ?", id));
        pollIds.forEach(id -> jdbc.update("delete from poll where id = ?", id));
        deviceIds.forEach(id -> jdbc.update("delete from device where id = ?", id));
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 서로_다른_사연을_풀_크기만큼_동시에_수정해도_연결이_고갈되지_않는다() throws Exception {
        CountDownLatch checking = holdTextChecks(POOL_SIZE);
        List<Fixture> targets =
                IntStream.range(0, POOL_SIZE).mapToObj(i -> createPoll()).toList();

        List<Future<EditPollResponse>> edits =
                targets.stream().map(target -> editTitle(target, "저녁 메뉴")).toList();

        assertAllWaitWithoutConnection(checking);
        release.countDown();
        for (Future<EditPollResponse> edit : edits) {
            assertThat(edit.get(10, TimeUnit.SECONDS).title()).isEqualTo("저녁 메뉴");
        }
        assertAllChecksRecorded(POOL_SIZE);
    }

    @Test
    void 같은_사연을_풀_크기만큼_동시에_수정해도_모두_저장된다() throws Exception {
        CountDownLatch checking = holdTextChecks(POOL_SIZE);
        Fixture target = createPoll();

        List<Future<EditPollResponse>> edits = IntStream.range(0, POOL_SIZE)
                .mapToObj(i -> editTitle(target, "저녁 메뉴 " + i))
                .toList();

        assertAllWaitWithoutConnection(checking);
        release.countDown();
        for (Future<EditPollResponse> edit : edits) {
            edit.get(10, TimeUnit.SECONDS);
        }
        assertThat(revision(target)).isEqualTo(1 + POOL_SIZE);
        assertAllChecksRecorded(POOL_SIZE);
    }

    @Test
    void 검사_중에_들어온_첫_투표는_바로_인정되고_수정은_거절된다() throws Exception {
        CountDownLatch checking = holdTextChecks(1);
        Fixture target = createPoll();
        Future<EditPollResponse> edit = editTitle(target, "저녁 메뉴");
        assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();

        long voter = insertDevice();
        var vote =
                new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(target.reasonPublicId()), null, false, null);
        executor.submit(() -> voteService.submit(target.slug(), null, voter, vote))
                .get(10, TimeUnit.SECONDS);
        release.countDown();

        assertRejected(edit, PollErrorCode.POLL_HAS_VOTES);
        assertThat(revision(target)).isEqualTo(1);
        assertThat(count("select count(*) from vote_reason_option where poll_id = ?", target.id()))
                .isEqualTo(1);
    }

    @Test
    void 검사_중에_삭제하면_바로_삭제되고_수정은_거절된다() throws Exception {
        CountDownLatch checking = holdTextChecks(1);
        Fixture target = createPoll();
        Future<EditPollResponse> edit = editTitle(target, "저녁 메뉴");
        assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();

        executor.submit(() -> deleteService.delete(AUTHOR, target.slug())).get(10, TimeUnit.SECONDS);
        release.countDown();

        assertRejected(edit, PollErrorCode.POLL_DELETED);
        assertThat(revision(target)).isEqualTo(1);
    }

    /** 탈퇴와 같은 순서(회원, 사연)로 잠근다. 수정이 사연을 잠근 채 회원을 잠그면 서로 기다린다. */
    @Test
    void 검사_중에_탈퇴가_사연을_숨기면_기다리지_않고_수정은_거절된다() throws Exception {
        CountDownLatch checking = holdTextChecks(1);
        Fixture target = createPoll();
        Future<EditPollResponse> edit = editTitle(target, "저녁 메뉴");
        assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();

        executor.submit(() -> transactions.executeWithoutResult(status -> {
                    members.lockForSessionChange(AUTHOR);
                    members.hideAuthoredPolls(AUTHOR);
                }))
                .get(10, TimeUnit.SECONDS);
        release.countDown();

        assertRejected(edit, PollErrorCode.POLL_NOT_EDITABLE);
        assertThat(revision(target)).isEqualTo(1);
    }

    @Test
    void 검사_중에_다른_문구가_바뀌면_검사하지_않은_조합을_저장하지_않고_거절한다() throws Exception {
        CountDownLatch checking = holdFirstTextCheck();
        Fixture target = createPoll();
        Future<EditPollResponse> edit = editTitle(target, "저녁 메뉴");
        assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();

        executor.submit(() -> service.edit(
                        AUTHOR,
                        target.slug(),
                        new EditPollRequest(null, null, null, null, null, null, "바뀐 설명", REASONS)))
                .get(10, TimeUnit.SECONDS);
        release.countDown();

        assertRejected(edit, PollErrorCode.POLL_EDIT_CONFLICT);
        assertThat(jdbc.queryForMap("select title, body, revision from poll where id = ?", target.id()))
                .containsEntry("title", "점심 메뉴")
                .containsEntry("body", "바뀐 설명")
                .containsEntry("revision", 2);
    }

    @Test
    void 같은_수정이_겹치면_둘_다_성공하고_한_번만_반영된다() throws Exception {
        CountDownLatch checking = holdTextChecks(2);
        Fixture target = createPoll();
        List<Future<EditPollResponse>> edits = List.of(editTitle(target, "저녁 메뉴"), editTitle(target, "저녁 메뉴"));
        assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();
        release.countDown();

        for (Future<EditPollResponse> edit : edits) {
            assertThat(edit.get(10, TimeUnit.SECONDS).title()).isEqualTo("저녁 메뉴");
        }
        assertThat(revision(target)).isEqualTo(2);
        assertThat(count("select attempt_count from ai_verdict where poll_id = ?", target.id()))
                .isEqualTo(2);
    }

    private record Fixture(long id, String slug, String reasonPublicId) {}

    private Fixture createPoll() {
        Fixture fixture = transactions.execute(status -> {
            Poll poll = polls.save(Poll.create(
                    AUTHOR,
                    null,
                    "점심 메뉴",
                    Category.DAILY,
                    JudgeType.BINARY,
                    "짜장면",
                    "짬뽕",
                    "",
                    PollDuration.HOURS_24,
                    Instant.now().minus(Duration.ofHours(1))));
            ReasonOption reason = reasons.save(ReasonOption.create(poll, Side.A, "원래 이유", false, 1));
            verdicts.save(AiVerdict.pending(poll, poll.getCreatedAt()));
            return new Fixture(poll.getId(), poll.getSlug(), reason.getPublicId());
        });
        pollIds.add(fixture.id());
        return fixture;
    }

    private Future<EditPollResponse> editTitle(Fixture target, String title) {
        return executor.submit(() -> service.edit(
                AUTHOR, target.slug(), new EditPollRequest(title, null, null, null, null, null, null, REASONS)));
    }

    /** 텍스트 검사를 {@link #release}까지 붙잡는다. 돌려준 래치는 검사가 expected건 시작되면 열린다. */
    private CountDownLatch holdTextChecks(int expected) {
        var checking = new CountDownLatch(expected);
        when(client.generateJson(any())).thenAnswer(invocation -> {
            if (isVerdict(invocation.getArgument(0))) {
                return VERDICT;
            }
            checking.countDown();
            release.await(30, TimeUnit.SECONDS);
            return MEANINGFUL;
        });
        return checking;
    }

    private CountDownLatch holdFirstTextCheck() {
        var checking = new CountDownLatch(1);
        when(client.generateJson(any())).thenAnswer(invocation -> {
            if (isVerdict(invocation.getArgument(0))) {
                return VERDICT;
            }
            boolean first = checking.getCount() == 1;
            checking.countDown();
            if (first) {
                release.await(30, TimeUnit.SECONDS);
            }
            return MEANINGFUL;
        });
        return checking;
    }

    private static boolean isVerdict(AiPrompt prompt) {
        return "ai_verdict".equals(prompt.schemaName());
    }

    private void assertAllWaitWithoutConnection(CountDownLatch checking) throws Exception {
        assertThat(checking.await(10, TimeUnit.SECONDS)).as("모든 수정이 AI 검사까지 도달").isTrue();
        var pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        assertThat(pool.getActiveConnections()).as("AI를 기다리는 동안 쥔 연결").isZero();
    }

    /** 연결을 얻지 못하면 AI가 정상 응답해도 검사가 FAILED로 남고 검토 대기열에 들어간다. */
    private void assertAllChecksRecorded(int expected) {
        assertThat(jdbc.queryForList(
                        "select status from ai_call where member_id = ? and type = 'TEXT_CHECK'", String.class, AUTHOR))
                .hasSize(expected)
                .containsOnly("READY");
        for (long id : pollIds) {
            assertThat(count("select count(*) from review where target_type = 'POLL' and target_id = ?", id))
                    .isZero();
        }
    }

    private static void assertRejected(Future<?> edit, ErrorCode expected) {
        assertThatThrownBy(() -> edit.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause()
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private int revision(Fixture target) {
        return count("select revision from poll where id = ?", target.id());
    }

    private int count(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }

    private long insertDevice() {
        String visitor = UUID.randomUUID().toString();
        jdbc.update("insert into device (visitor_cookie_digest) values (unhex(sha2(?, 256)))", visitor);
        long id = jdbc.queryForObject(
                "select id from device where visitor_cookie_digest = unhex(sha2(?, 256))", Long.class, visitor);
        deviceIds.add(id);
        return id;
    }

    private void awaitAsyncIdle() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (applicationTaskExecutor.getActiveCount() > 0
                || !applicationTaskExecutor.getThreadPoolExecutor().getQueue().isEmpty()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("비동기 작업이 끝나지 않았다");
            }
            Thread.sleep(20);
        }
    }
}
