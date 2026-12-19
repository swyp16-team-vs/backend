package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.service.MutableClockConfig.MutableClock;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointFixture.TestPoll;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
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

@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class VotePointTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant DAY_1 =
            LocalDate.of(2026, 12, 1).atTime(9, 0).atZone(KST).toInstant();
    private static final String OPINION = "A 쪽이 조금 더 현실적이라고 생각해요.";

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

    /** 사연 n개를 만든다. 기한이 일주일이라 테스트 안에서 시각을 옮겨도 마감되지 않는다. */
    private List<TestPoll> polls(int n) {
        List<TestPoll> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            result.add(fixture.poll(author, DAY_1.minus(Duration.ofHours(1))));
        }
        return result;
    }

    private void vote(Member voter, TestPoll poll) {
        votes.submit(poll.slug(), login(voter), voter.deviceId(), plain());
    }

    private static AuthenticatedMember login(Member voter) {
        return new AuthenticatedMember(voter.id(), voter.deviceId());
    }

    private static SubmitVoteRequest plain() {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null);
    }

    /** 하루 순번 기본점만 보려고 연속 판결이 생기지 않게 투표마다 31분씩 띄운다. */
    private void voteSpaced(Member voter, List<TestPoll> targets) {
        for (TestPoll poll : targets) {
            clock.set(clock.instant().plus(Duration.ofMinutes(31)));
            vote(voter, poll);
        }
    }

    @Test
    void 첫_판결은_첫_판결_보너스와_기본점을_합해_35점이다() {
        Member voter = fixture.member(true, DAY_1);

        vote(voter, polls(1).getFirst());

        assertThat(fixture.points(voter.id())).isEqualTo(35);
        assertThat(fixture.rows(voter.id(), "FIRST_VOTE")).isEqualTo(1);
    }

    @Test
    void 전문_읽기_이유_선택_기타_의견을_모두_하면_첫_판결은_42점이다() {
        Member voter = fixture.member(true, DAY_1);
        TestPoll poll = polls(1).getFirst();
        // 이유 두 개(일반, 기타)를 골라도 이유 보너스는 한 번이다.
        var request = new SubmitVoteRequest(
                InputMode.BUTTON, "A", null, List.of(poll.reasonPublicId(), poll.otherPublicId()), OPINION, true, null);

        votes.submit(poll.slug(), login(voter), voter.deviceId(), request);

        assertThat(fixture.points(voter.id())).isEqualTo(42);
        assertThat(fixture.points(voter.id(), "VOTE_REASON")).isEqualTo(2);
    }

    @Test
    void 재가입_제한_회원은_첫_판결_보너스_없이_기본점만_받는다() {
        Member voter = fixture.member(false, DAY_1);

        vote(voter, polls(1).getFirst());

        assertThat(fixture.points(voter.id())).isEqualTo(5);
    }

    @Test
    void 하루_10번째까지_5점_30번째까지_2점이고_31번째는_보너스도_주지_않는다() {
        Member voter = fixture.member(false, DAY_1);
        clock.set(LocalDate.of(2026, 12, 1).atStartOfDay(KST).toInstant());
        List<TestPoll> targets = polls(31);

        voteSpaced(voter, targets.subList(0, 30));
        int afterThirty = fixture.points(voter.id());
        clock.set(clock.instant().plus(Duration.ofMinutes(31)));
        var fullBonus = new SubmitVoteRequest(
                InputMode.BUTTON, "A", null, List.of(targets.get(30).reasonPublicId()), null, true, null);
        votes.submit(targets.get(30).slug(), login(voter), voter.deviceId(), fullBonus);

        assertThat(afterThirty).isEqualTo(10 * 5 + 20 * 2);
        assertThat(fixture.points(voter.id())).isEqualTo(afterThirty);
    }

    @Test
    void 다음_날에는_순번을_다시_센다() {
        Member voter = fixture.member(false, DAY_1);
        List<TestPoll> targets = polls(12);
        clock.set(LocalDate.of(2026, 12, 1).atStartOfDay(KST).toInstant());
        voteSpaced(voter, targets.subList(0, 11));
        clock.set(LocalDate.of(2026, 12, 2).atStartOfDay(KST).toInstant().plus(Duration.ofHours(9)));

        vote(voter, targets.get(11));

        assertThat(fixture.points(voter.id(), "VOTE")).isEqualTo(10 * 5 + 2 + 5);
    }

    @Test
    void 익명_투표는_적립하지_않는다() {
        Member anonymousDevice = fixture.member(true, DAY_1);
        TestPoll poll = polls(1).getFirst();

        votes.submit(poll.slug(), null, anonymousDevice.deviceId(), plain());

        assertThat(db.queryForObject("SELECT COUNT(*) FROM point WHERE poll_id = ?", Integer.class, poll.id()))
                .isZero();
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM server_event WHERE poll_id = ? AND event_type = 'VOTE_SUBMITTED'",
                        Integer.class,
                        poll.id()))
                .isZero();
    }

    @Test
    void 연속_판결은_30분_이내로_이어진_5번째에만_주고_10번째에는_주지_않는다() {
        Member voter = fixture.member(false, DAY_1);
        List<TestPoll> targets = polls(10);

        for (TestPoll poll : targets) {
            clock.set(clock.instant().plus(Duration.ofMinutes(30)));
            vote(voter, poll);
        }

        assertThat(fixture.rows(voter.id(), "VOTE_STREAK_5")).isEqualTo(1);
    }

    @Test
    void 연속이_끊긴_뒤_새로_5건을_채우면_다시_주고_자정을_넘어도_이어진다() {
        Member voter = fixture.member(false, DAY_1);
        List<TestPoll> targets = polls(10);
        // 첫 연속은 자정 직전에 시작해 자정을 넘긴다.
        clock.set(LocalDate.of(2026, 12, 1).atTime(23, 0).atZone(KST).toInstant());
        for (TestPoll poll : targets.subList(0, 5)) {
            clock.set(clock.instant().plus(Duration.ofMinutes(20)));
            vote(voter, poll);
        }
        clock.set(clock.instant().plus(Duration.ofMinutes(31)));
        for (TestPoll poll : targets.subList(5, 10)) {
            vote(voter, poll);
            clock.set(clock.instant().plus(Duration.ofMinutes(10)));
        }

        assertThat(fixture.rows(voter.id(), "VOTE_STREAK_5")).isEqualTo(2);
    }

    @Test
    void 같은_회원이_서로_다른_사연에_동시에_투표해도_첫_판결과_순번이_정확하다() throws Exception {
        Member voter = fixture.member(true, DAY_1);
        int threads = 10;
        List<TestPoll> targets = polls(threads);
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> results = new ArrayList<>();

        try {
            for (TestPoll poll : targets) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    vote(voter, poll);
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // 회원 잠금으로 직렬화되어 첫 판결은 한 번, 순번 1~10은 모두 5점, 같은 시각의 연속은 5번째에 한 번이다.
        assertThat(fixture.rows(voter.id(), "FIRST_VOTE")).isEqualTo(1);
        assertThat(fixture.points(voter.id(), "VOTE")).isEqualTo(10 * 5);
        assertThat(fixture.rows(voter.id(), "VOTE_STREAK_5")).isEqualTo(1);
        assertThat(fixture.points(voter.id())).isEqualTo(30 + 50 + 5);
    }
}
