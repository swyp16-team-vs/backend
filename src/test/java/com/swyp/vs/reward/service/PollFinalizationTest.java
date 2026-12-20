package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.service.MutableClockConfig.MutableClock;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointFixture.TestPoll;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.PollFinalizationJob;
import com.swyp.vs.vote.service.PollFinalizer;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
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

/** 마감 배치의 다수, 소수, 팽팽, AI 판정과 마감 뱃지, 재실행, 동시 실행 */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class PollFinalizationTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant DAY_1 =
            LocalDate.of(2026, 12, 1).atTime(9, 0).atZone(KST).toInstant();
    private static final Instant CREATED = DAY_1.minus(Duration.ofHours(1));
    // 일주일 기한이라 이때는 마감이 지났다.
    private static final Instant EXPIRES = CREATED.plus(Duration.ofDays(7));
    private static final Instant AFTER_CLOSE = EXPIRES.plus(Duration.ofMinutes(5));

    @Autowired
    PollFinalizer finalizer;

    @Autowired
    PollFinalizationJob job;

    @Autowired
    VoteSubmissionService votes;

    @Autowired
    MutableClock clock;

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
    Member author;

    @BeforeEach
    void setUp() {
        fixture = new PointFixture(db, tx, members, polls, reasons, verdicts);
        clock.set(DAY_1);
        author = fixture.member(true, DAY_1);
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private TestPoll scalePoll() {
        return fixture.poll(author, CREATED, Category.DAILY, JudgeType.SCALE);
    }

    /** 회원 없는 투표를 n표 넣는다. */
    private void anonymousVotes(TestPoll poll, int n, int decisionValue) {
        for (int i = 0; i < n; i++) {
            fixture.insertVote(poll.id(), null, fixture.device(), decisionValue, DAY_1);
        }
    }

    private Member voter(TestPoll poll, int decisionValue) {
        Member voter = fixture.member(true, DAY_1);
        fixture.insertVote(poll.id(), voter.id(), voter.deviceId(), decisionValue, DAY_1);
        return voter;
    }

    private boolean finalizeAfterClose(TestPoll poll) {
        clock.set(AFTER_CLOSE);
        return finalizer.finalizePoll(poll.id());
    }

    @Test
    void A_B_표_수로_다수와_소수를_정하고_중립_투표는_어느_쪽에도_세지_않는다() {
        TestPoll poll = scalePoll();
        // 평균은 A쪽(9점)으로 기울어도 표 수는 B가 많다.
        Member a = voter(poll, 10);
        Member b = voter(poll, 1);
        Member neutral = voter(poll, 5);
        anonymousVotes(poll, 3, 10);
        anonymousVotes(poll, 4, 4);

        assertThat(finalizeAfterClose(poll)).isTrue();

        assertThat(fixture.events(a.id(), "FINALIZED_MINORITY")).isEqualTo(1);
        assertThat(fixture.events(b.id(), "FINALIZED_MAJORITY")).isEqualTo(1);
        assertThat(fixture.events(neutral.id(), "FINALIZED_MAJORITY")
                        + fixture.events(neutral.id(), "FINALIZED_MINORITY"))
                .isZero();
        assertThat(fixture.events(neutral.id(), "FINALIZED_TIE")).isZero();
    }

    @Test
    void A_B_표_수가_같으면_중립을_포함한_모든_투표자를_팽팽으로_세고_다수_소수는_없다() {
        TestPoll poll = scalePoll();
        Member a = voter(poll, 8);
        Member neutral = voter(poll, 5);
        anonymousVotes(poll, 3, 7);
        anonymousVotes(poll, 4, 2);
        anonymousVotes(poll, 1, 5);

        finalizeAfterClose(poll);

        assertThat(fixture.events(a.id(), "FINALIZED_TIE")).isEqualTo(1);
        assertThat(fixture.events(neutral.id(), "FINALIZED_TIE")).isEqualTo(1);
        assertThat(fixture.events(a.id(), "FINALIZED_MAJORITY") + fixture.events(a.id(), "FINALIZED_MINORITY"))
                .isZero();
    }

    @Test
    void 모든_표가_중립이면_사람_판정을_하지_않는다() {
        TestPoll poll = scalePoll();
        Member neutral = voter(poll, 5);
        anonymousVotes(poll, 9, 5);

        finalizeAfterClose(poll);

        assertThat(outcomeRows(poll)).isZero();
        assertThat(fixture.events(neutral.id(), "FINALIZED_TIE")).isZero();
    }

    @Test
    void 열_표_미만인_사연은_판정하지_않고_마감만_표시한다() {
        TestPoll poll = scalePoll();
        voter(poll, 10);
        anonymousVotes(poll, 8, 10);

        assertThat(finalizeAfterClose(poll)).isTrue();

        assertThat(outcomeRows(poll)).isZero();
        assertThat(finalizedAt(poll)).isNotNull();
    }

    @Test
    void 공개가_아닌_사연은_판정하지_않는다() {
        TestPoll poll = scalePoll();
        anonymousVotes(poll, 10, 10);
        db.update("UPDATE poll SET visibility = 'HIDDEN' WHERE id = ?", poll.id());

        finalizeAfterClose(poll);

        assertThat(outcomeRows(poll)).isZero();
        assertThat(finalizedAt(poll)).isNotNull();
    }

    @Test
    void AI와_같은_쪽이면_일치_다른_쪽이면_불일치이고_중립_투표는_세지_않는다() {
        TestPoll poll = scalePoll();
        fixture.readyAi(poll.id(), 8);
        Member agree = voter(poll, 6);
        Member disagree = voter(poll, 3);
        Member neutral = voter(poll, 5);
        anonymousVotes(poll, 7, 9);

        finalizeAfterClose(poll);

        assertThat(fixture.events(agree.id(), "FINALIZED_AI_AGREE")).isEqualTo(1);
        assertThat(fixture.events(disagree.id(), "FINALIZED_AI_DISAGREE")).isEqualTo(1);
        assertThat(fixture.events(neutral.id(), "FINALIZED_AI_AGREE")
                        + fixture.events(neutral.id(), "FINALIZED_AI_DISAGREE"))
                .isZero();
    }

    @Test
    void AI가_중립이거나_판결이_준비되지_않았으면_AI_판정을_하지_않는다() {
        TestPoll neutralAi = scalePoll();
        fixture.readyAi(neutralAi.id(), 5);
        anonymousVotes(neutralAi, 10, 9);
        TestPoll pendingAi = scalePoll();
        anonymousVotes(pendingAi, 10, 9);

        finalizeAfterClose(neutralAi);
        finalizer.finalizePoll(pendingAi.id());

        assertThat(aiRows(neutralAi)).isZero();
        assertThat(aiRows(pendingAi)).isZero();
    }

    @Test
    void 기준에_닿으면_마감_뱃지를_준다() {
        TestPoll poll = scalePoll();
        fixture.readyAi(poll.id(), 9);
        Member minority = voter(poll, 10);
        Member majority = voter(poll, 0);
        fixture.priorEvents(minority.id(), "FINALIZED_MINORITY", 4);
        fixture.priorEvents(minority.id(), "FINALIZED_AI_AGREE", 9);
        fixture.priorEvents(majority.id(), "FINALIZED_MAJORITY", 9);
        fixture.priorEvents(majority.id(), "FINALIZED_AI_DISAGREE", 9);
        anonymousVotes(poll, 8, 0);

        finalizeAfterClose(poll);

        // 10: 용기 있는 한 표, 11: 민심 리더, 13: AI와 통한 사이, 14: AI에 맞선 배심원
        assertThat(fixture.badges(minority.id())).contains(10L, 13L).doesNotContain(11L);
        assertThat(fixture.badges(majority.id())).contains(11L, 14L).doesNotContain(10L);
    }

    @Test
    void 팽팽한_사연에_세_번_판결하면_균형_감각을_준다() {
        TestPoll poll = scalePoll();
        Member voter = voter(poll, 5);
        fixture.priorEvents(voter.id(), "FINALIZED_TIE", 2);
        anonymousVotes(poll, 5, 10);
        anonymousVotes(poll, 5, 0);

        finalizeAfterClose(poll);

        assertThat(fixture.badges(voter.id())).contains(12L);
    }

    @Test
    void 다시_실행해도_결과와_뱃지를_중복으로_남기지_않는다() {
        TestPoll poll = scalePoll();
        Member voter = voter(poll, 10);
        anonymousVotes(poll, 9, 10);

        assertThat(finalizeAfterClose(poll)).isTrue();
        assertThat(finalizer.finalizePoll(poll.id())).isFalse();

        assertThat(fixture.events(voter.id(), "FINALIZED_MAJORITY")).isEqualTo(1);
        assertThat(outcomeRows(poll)).isEqualTo(10);
    }

    @Test
    void 익명_투표의_결과는_회원_없이_남긴다() {
        TestPoll poll = scalePoll();
        anonymousVotes(poll, 10, 10);

        finalizeAfterClose(poll);

        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM server_event WHERE poll_id = ? AND event_type = 'FINALIZED_MAJORITY'"
                                + " AND member_id IS NULL",
                        Integer.class,
                        poll.id()))
                .isEqualTo(10);
    }

    @Test
    void 배치는_유예가_지난_사연만_처리한다() {
        TestPoll poll = scalePoll();
        anonymousVotes(poll, 10, 10);

        clock.set(EXPIRES.plusSeconds(30));
        job.finalizeExpired();
        assertThat(finalizedAt(poll)).isNull();

        clock.set(AFTER_CLOSE);
        job.finalizeExpired();
        assertThat(finalizedAt(poll)).isNotNull();
    }

    @Test
    void 같은_사연을_두_배치가_동시에_처리해도_한_번만_반영된다() throws Exception {
        TestPoll poll = scalePoll();
        Member voter = voter(poll, 10);
        fixture.priorEvents(voter.id(), "FINALIZED_MAJORITY", 9);
        anonymousVotes(poll, 9, 10);
        clock.set(AFTER_CLOSE);

        List<Boolean> results = concurrently(2, () -> {
            try {
                return finalizer.finalizePoll(poll.id());
            } catch (RuntimeException e) {
                return false;
            }
        });

        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(outcomeRows(poll)).isEqualTo(10);
        assertThat(fixture.events(voter.id(), "FINALIZED_MAJORITY")).isEqualTo(10);
        assertThat(fixture.badges(voter.id())).containsOnlyOnce(11L);
    }

    @Test
    void 마감_직후_늦은_투표와_배치가_겹쳐도_교착_없이_투표는_마감으로_거절된다() throws Exception {
        for (int round = 0; round < 5; round++) {
            clock.set(DAY_1);
            TestPoll poll = fixture.poll(author, CREATED, Category.DAILY);
            List<Member> lateVoters = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                lateVoters.add(voter(poll, 10));
            }
            Member late = fixture.member(true, DAY_1);
            clock.set(AFTER_CLOSE);

            List<String> results = concurrently(2, new Callable<>() {
                private final java.util.concurrent.atomic.AtomicInteger turn =
                        new java.util.concurrent.atomic.AtomicInteger();

                @Override
                public String call() {
                    if (turn.getAndIncrement() == 0) {
                        finalizer.finalizePoll(poll.id());
                        return "finalized";
                    }
                    try {
                        votes.submit(
                                poll.slug(),
                                new AuthenticatedMember(late.id(), late.deviceId()),
                                late.deviceId(),
                                new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null));
                        return "voted";
                    } catch (BusinessException e) {
                        return "closed";
                    }
                }
            });

            assertThat(results).containsExactlyInAnyOrder("finalized", "closed");
            assertThat(fixture.events(lateVoters.getFirst().id(), "FINALIZED_MAJORITY"))
                    .isEqualTo(1);
        }
    }

    @Test
    void 마감_전에는_마감_표시를_남길_수_없다() {
        TestPoll poll = scalePoll();

        assertThatThrownBy(() -> finalizer.finalizePoll(poll.id())).isInstanceOf(RuntimeException.class);
        assertThat(finalizedAt(poll)).isNull();
    }

    private int outcomeRows(TestPoll poll) {
        return db.queryForObject(
                "SELECT COUNT(*) FROM server_event WHERE poll_id = ? AND event_type IN"
                        + " ('FINALIZED_MAJORITY', 'FINALIZED_MINORITY', 'FINALIZED_TIE', 'FINALIZED_AI_AGREE', 'FINALIZED_AI_DISAGREE')",
                Integer.class,
                poll.id());
    }

    private int aiRows(TestPoll poll) {
        return db.queryForObject(
                "SELECT COUNT(*) FROM server_event WHERE poll_id = ? AND event_type IN"
                        + " ('FINALIZED_AI_AGREE', 'FINALIZED_AI_DISAGREE')",
                Integer.class,
                poll.id());
    }

    private Object finalizedAt(TestPoll poll) {
        return db.queryForObject("SELECT finalized_at FROM poll WHERE id = ?", Object.class, poll.id());
    }

    private static <T> List<T> concurrently(int threads, Callable<T> action) throws Exception {
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return action.call();
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
