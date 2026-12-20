package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.PointRewarder;
import com.swyp.vs.reward.domain.PointAction;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Item;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Toast;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointLedger.Entry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 포인트 적립 토스트 수령. 테스트마다 새 회원을 써서 서로 격리한다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class PointToastServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final int THREADS = 8;

    @Autowired
    PointToastService toasts;

    @Autowired
    PointLedger ledger;

    @Autowired
    PointRewarder rewarder;

    @Autowired
    JdbcTemplate db;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MemberQuery members;

    @Autowired
    PollRepository polls;

    @Autowired
    ReasonOptionRepository reasons;

    @Autowired
    AiVerdictRepository verdicts;

    PointFixture fixture;
    Member member;

    @BeforeEach
    void setUp() {
        fixture = new PointFixture(db, tx, members, polls, reasons, verdicts);
        member = fixture.member(true, NOW);
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private long event(long memberId) {
        String key = "test-toast:" + UUID.randomUUID();
        db.update(
                "INSERT INTO server_event (member_id, event_type, idempotency_key) VALUES (?, 'TEST', ?)",
                memberId,
                key);
        return db.queryForObject("SELECT id FROM server_event WHERE idempotency_key = ?", Long.class, key);
    }

    private void grant(long memberId, Entry... entries) {
        long eventId = event(memberId);
        tx.executeWithoutResult(status -> ledger.grant(memberId, null, eventId, List.of(entries), NOW));
    }

    @Test
    void 적립을_근거_이벤트별_토스트로_묶어_적립_순으로_돌려준다() {
        grant(member.id(), new Entry(PointAction.FIRST_ATTENDANCE, 30));
        grant(member.id(), new Entry(PointAction.VOTE, 5), new Entry(PointAction.VOTE_FULL_READ, 2));

        assertThat(toasts.claimToasts(member.id()).toasts())
                .containsExactly(
                        new Toast(30, List.of(new Item("FIRST_ATTENDANCE", 30))),
                        new Toast(7, List.of(new Item("VOTE", 5), new Item("VOTE_FULL_READ", 2))));
    }

    @Test
    void 한_번_수령한_적립은_다시_돌려주지_않는다() {
        grant(member.id(), new Entry(PointAction.ATTENDANCE, 2));
        toasts.claimToasts(member.id());

        assertThat(toasts.claimToasts(member.id()).toasts()).isEmpty();

        grant(member.id(), new Entry(PointAction.VOTE, 5));
        assertThat(toasts.claimToasts(member.id()).toasts())
                .containsExactly(new Toast(5, List.of(new Item("VOTE", 5))));
    }

    @Test
    void 사연_등록_적립과_등록_포인트_회수는_돌려주지_않는다() {
        long pollId = fixture.poll(member, NOW).id();
        long created = event(member.id());
        long deleted = event(member.id());
        tx.executeWithoutResult(status -> {
            rewarder.rewardPollCreated(member.id(), pollId, created, true, NOW);
            rewarder.revokePollRegistration(member.id(), pollId, deleted, NOW);
        });

        assertThat(fixture.rows(member.id(), "POLL_REGISTRATION_REVOKED")).isEqualTo(1);
        assertThat(toasts.claimToasts(member.id()).toasts()).isEmpty();
    }

    @Test
    void 다른_회원의_적립은_건드리지_않는다() {
        Member other = fixture.member(true, NOW);
        grant(other.id(), new Entry(PointAction.VOTE, 5));

        assertThat(toasts.claimToasts(member.id()).toasts()).isEmpty();
        assertThat(toasts.claimToasts(other.id()).toasts()).hasSize(1);
    }

    @Test
    void 토스트를_동시에_수령해도_적립은_한_요청에만_돌려준다() throws Exception {
        grant(member.id(), new Entry(PointAction.FIRST_ATTENDANCE, 30));
        grant(member.id(), new Entry(PointAction.VOTE, 5), new Entry(PointAction.VOTE_FULL_READ, 2));
        grant(member.id(), new Entry(PointAction.SHARE_INFLOW, 2));
        var ready = new CountDownLatch(THREADS);
        var start = new CountDownLatch(1);
        List<Item> claimed = new ArrayList<>();

        try (var pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<List<Toast>>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return toasts.claimToasts(member.id()).toasts();
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<List<Toast>> future : futures) {
                future.get(60, TimeUnit.SECONDS).forEach(toast -> claimed.addAll(toast.items()));
            }
        }

        assertThat(claimed)
                .containsExactlyInAnyOrder(
                        new Item("FIRST_ATTENDANCE", 30),
                        new Item("VOTE", 5),
                        new Item("VOTE_FULL_READ", 2),
                        new Item("SHARE_INFLOW", 2));
    }
}
