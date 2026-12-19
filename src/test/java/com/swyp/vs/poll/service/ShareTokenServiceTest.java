package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.reward.UnlockedBadge;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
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

/** 동시 요청에서 UNIQUE 제약과 재시도를 확인하려고 테스트 트랜잭션 없이 실제로 커밋한다. 사연마다 새로 만들어 테스트끼리 섞이지 않는다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ShareTokenServiceTest {

    private static final int THREADS = 10;

    @Autowired
    private ShareTokenService service;

    @Autowired
    private PollRepository polls;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> memberIds = new ArrayList<>();
    private final List<Long> deviceIds = new ArrayList<>();
    private long pollId;
    private String slug;

    /** 커밋한 데이터를 지워 고정 id로 기기를 넣는 다른 테스트와 겹치지 않게 한다. 공유 토큰은 사연 삭제를 따라 지워진다. */
    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM poll WHERE id = ?", pollId);
        memberIds.forEach(id -> jdbc.update("DELETE FROM member WHERE id = ?", id));
        deviceIds.forEach(id -> jdbc.update("DELETE FROM device WHERE id = ?", id));
    }

    @BeforeEach
    void setUp() {
        long author = insertMember();
        Poll poll = polls.save(Poll.create(
                author,
                null,
                "점심 메뉴",
                Category.DAILY,
                JudgeType.BINARY,
                "짜장면",
                "짬뽕",
                "",
                PollDuration.HOURS_24,
                Instant.now().minus(Duration.ofHours(1))));
        pollId = poll.getId();
        slug = poll.getSlug();
    }

    @Test
    void 비로그인_공유자가_다시_요청하면_같은_토큰을_돌려준다() {
        long device = insertDevice();

        var first = service.issue(slug, null, device);
        var second = service.issue(slug, null, device);

        assertThat(second.token()).isEqualTo(first.token()).hasSize(22);
        assertThat(first.unlockedBadges()).isEmpty();
        assertThat(countLinks()).isEqualTo(1);
        assertThat(sharerMemberOf(first.token())).isNull();
    }

    @Test
    void 비로그인으로_만든_토큰은_같은_기기로_로그인하면_회원을_연결하고_같은_토큰을_돌려준다() {
        long device = insertDevice();
        long member = insertMember();
        String anonymous = service.issue(slug, null, device).token();

        String loggedIn = service.issue(slug, member, device).token();

        assertThat(loggedIn).isEqualTo(anonymous);
        assertThat(sharerMemberOf(loggedIn)).isEqualTo(member);
        assertThat(countLinks()).isEqualTo(1);
    }

    @Test
    void 로그인_회원의_첫_발급에_첫_공유_뱃지를_해금하고_다시_받으면_비어_있다() {
        long member = insertMember();
        long device = insertDevice();

        var first = service.issue(slug, member, device);
        var again = service.issue(slug, member, device);

        assertThat(first.unlockedBadges()).containsExactly(new UnlockedBadge(3, "첫 공유"));
        assertThat(again.unlockedBadges()).isEmpty();
    }

    @Test
    void 비로그인_토큰에_회원을_연결할_때_첫_공유_뱃지를_해금한다() {
        long device = insertDevice();
        long member = insertMember();
        assertThat(service.issue(slug, null, device).unlockedBadges()).isEmpty();

        var linked = service.issue(slug, member, device);

        assertThat(linked.unlockedBadges()).containsExactly(new UnlockedBadge(3, "첫 공유"));
    }

    @Test
    void 기기의_토큰이_다른_회원에게_연결돼_있으면_그대로_돌려주고_연결을_바꾸지_않는다() {
        long device = insertDevice();
        long owner = insertMember();
        long other = insertMember();
        String token = service.issue(slug, owner, device).token();

        String again = service.issue(slug, other, device).token();

        assertThat(again).isEqualTo(token);
        assertThat(sharerMemberOf(token)).isEqualTo(owner);
        assertThat(countLinks()).isEqualTo(1);
    }

    @Test
    void 로그인_공유자는_다른_기기에서도_같은_토큰을_받는다() {
        long member = insertMember();
        String first = service.issue(slug, member, insertDevice()).token();

        String second = service.issue(slug, member, insertDevice()).token();

        assertThat(second).isEqualTo(first);
        assertThat(countLinks()).isEqualTo(1);
    }

    @Test
    void 공유자가_다르면_토큰도_다르다() {
        String a = service.issue(slug, null, insertDevice()).token();
        String b = service.issue(slug, null, insertDevice()).token();

        assertThat(a).isNotEqualTo(b);
        assertThat(countLinks()).isEqualTo(2);
    }

    @Test
    void 공개되지_않은_사연은_발급하지_않는다() {
        long device = insertDevice();
        assertError(() -> service.issue("no-such-slug", null, device), PollErrorCode.POLL_NOT_FOUND);

        jdbc.update("UPDATE poll SET visibility = 'HIDDEN' WHERE id = ?", pollId);
        assertError(() -> service.issue(slug, null, device), PollErrorCode.POLL_HIDDEN);

        jdbc.update("UPDATE poll SET visibility = 'PENDING' WHERE id = ?", pollId);
        assertError(() -> service.issue(slug, null, device), PollErrorCode.POLL_HIDDEN);

        jdbc.update("UPDATE poll SET visibility = 'DELETED', deleted_at = NOW(6) WHERE id = ?", pollId);
        assertError(() -> service.issue(slug, null, device), PollErrorCode.POLL_DELETED);

        assertThat(countLinks()).isZero();
    }

    @Test
    void 같은_기기가_동시에_요청해도_토큰은_하나만_만든다() throws Exception {
        long device = insertDevice();

        Set<String> tokens =
                runConcurrently(() -> service.issue(slug, null, device).token());

        assertThat(tokens).hasSize(1);
        assertThat(countLinks()).isEqualTo(1);
    }

    @Test
    void 같은_회원이_여러_기기에서_동시에_요청해도_토큰은_하나만_만든다() throws Exception {
        long member = insertMember();
        List<Long> devices = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            devices.add(insertDevice());
        }
        var next = new AtomicInteger();

        Set<String> tokens = runConcurrently(() ->
                service.issue(slug, member, devices.get(next.getAndIncrement())).token());

        assertThat(tokens).hasSize(1);
        assertThat(countLinks()).isEqualTo(1);
        assertThat(sharerMemberOf(tokens.iterator().next())).isEqualTo(member);
    }

    @Test
    void 비로그인_토큰에_여러_회원이_동시에_연결해도_한_회원만_연결된다() throws Exception {
        long device = insertDevice();
        String anonymous = service.issue(slug, null, device).token();
        List<Long> members = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            members.add(insertMember());
        }
        var next = new AtomicInteger();

        Set<String> tokens = runConcurrently(() ->
                service.issue(slug, members.get(next.getAndIncrement()), device).token());

        assertThat(tokens).containsExactly(anonymous);
        assertThat(countLinks()).isEqualTo(1);
        assertThat(members).contains(sharerMemberOf(anonymous));
    }

    /** 모든 스레드를 준비시킨 뒤 한꺼번에 시작하고, 받은 토큰을 모은다. 예외가 나면 get()에서 테스트가 실패한다. */
    private static Set<String> runConcurrently(Callable<String> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(THREADS)) {
            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new AssertionError("동시 요청 시작 대기 시간 초과");
                    }
                    return task.call();
                }));
            }
            try {
                assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            Set<String> tokens = new HashSet<>();
            for (Future<String> result : results) {
                tokens.add(result.get(60, TimeUnit.SECONDS));
            }
            return tokens;
        }
    }

    private long countLinks() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM share_link WHERE poll_id = ?", Long.class, pollId);
    }

    private Long sharerMemberOf(String token) {
        return jdbc.queryForObject("SELECT sharer_member_id FROM share_link WHERE token = ?", Long.class, token);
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
