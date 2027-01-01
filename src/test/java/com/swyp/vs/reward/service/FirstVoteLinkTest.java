package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.FirstVoteCredit;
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
import com.swyp.vs.vote.service.PollFinalizer;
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

/** 비로그인 첫 판결을 30분 안에 로그인한 계정에 연결하고 판결 포인트를 소급한다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class FirstVoteLinkTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant DAY_1 =
            LocalDate.of(2026, 12, 1).atTime(9, 0).atZone(KST).toInstant();
    private static final Duration WINDOW = Duration.ofMinutes(30);

    @Autowired
    FirstVoteCredit credit;

    @Autowired
    VoteSubmissionService votes;

    @Autowired
    PollFinalizer finalizer;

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

    private TestPoll poll() {
        return fixture.poll(author, DAY_1.minus(Duration.ofHours(1)));
    }

    private static SubmitVoteRequest plain() {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null);
    }

    private void anonymousVote(TestPoll poll, long deviceId, Instant at) {
        clock.set(at);
        votes.submit(poll.slug(), null, deviceId, plain());
    }

    private void loginVote(Member voter, TestPoll poll, Instant at) {
        clock.set(at);
        votes.submit(poll.slug(), new AuthenticatedMember(voter.id(), voter.deviceId()), voter.deviceId(), plain());
    }

    private void link(Member member, long deviceId, Instant loginCompletedAt) {
        clock.set(loginCompletedAt);
        // 로그인 트랜잭션이 커밋된 뒤 부르는 것과 같이 바깥 트랜잭션 없이 부른다.
        credit.linkEligibleVote(member.id(), deviceId, loginCompletedAt);
    }

    private Long voteMember(TestPoll poll, long deviceId) {
        return db.queryForObject(
                "SELECT member_id FROM vote WHERE poll_id = ? AND device_id = ?", Long.class, poll.id(), deviceId);
    }

    @Test
    void 투표_뒤_정확히_30분에_로그인하면_연결하고_첫_판결_포인트를_소급한다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll poll = poll();
        anonymousVote(poll, member.deviceId(), DAY_1);

        link(member, member.deviceId(), DAY_1.plus(WINDOW));

        assertThat(voteMember(poll, member.deviceId())).isEqualTo(member.id());
        assertThat(fixture.points(member.id())).isEqualTo(35);
        assertThat(fixture.badges(member.id())).contains(1L);
    }

    @Test
    void 투표_뒤_30분이_지나_로그인하면_연결하지_않는다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll poll = poll();
        anonymousVote(poll, member.deviceId(), DAY_1);

        link(member, member.deviceId(), DAY_1.plus(WINDOW).plusSeconds(1));

        assertThat(voteMember(poll, member.deviceId())).isNull();
        assertThat(fixture.points(member.id())).isZero();
    }

    @Test
    void 기기의_최초_투표가_아니면_연결하지_않는다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll first = poll();
        TestPoll second = poll();
        anonymousVote(first, member.deviceId(), DAY_1.minus(Duration.ofHours(2)));
        anonymousVote(second, member.deviceId(), DAY_1);

        link(member, member.deviceId(), DAY_1.plusSeconds(60));

        assertThat(voteMember(second, member.deviceId())).isNull();
        assertThat(voteMember(first, member.deviceId())).isNull();
    }

    @Test
    void 계정이_이미_같은_사연에_투표했으면_연결하지_않는다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll poll = poll();
        long browser = fixture.device();
        loginVote(member, poll, DAY_1.minus(Duration.ofHours(1)));
        anonymousVote(poll, browser, DAY_1);

        link(member, browser, DAY_1.plusSeconds(60));

        assertThat(voteMember(poll, browser)).isNull();
    }

    @Test
    void 첫_판결_보너스를_이미_받은_계정은_일반_판결_포인트만_받는다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll earlier = poll();
        TestPoll poll = poll();
        long browser = fixture.device();
        loginVote(member, earlier, DAY_1.minus(Duration.ofHours(3)));
        anonymousVote(poll, browser, DAY_1);

        link(member, browser, DAY_1.plusSeconds(60));

        assertThat(voteMember(poll, browser)).isEqualTo(member.id());
        assertThat(fixture.points(member.id(), "FIRST_VOTE")).isEqualTo(30);
        assertThat(fixture.points(member.id(), "VOTE")).isEqualTo(10);
    }

    @Test
    void 하루_순번은_로그인한_날이_아니라_투표한_날로_센다() {
        Member member = fixture.member(false, DAY_1);
        Instant lateNight = LocalDate.of(2026, 12, 1).atTime(23, 50).atZone(KST).toInstant();
        for (int i = 0; i < 10; i++) {
            fixture.insertVote(poll().id(), member.id(), fixture.device(), 10, DAY_1.plus(Duration.ofMinutes(i)));
        }
        TestPoll poll = poll();
        long browser = fixture.device();
        anonymousVote(poll, browser, lateNight);

        link(member, browser, lateNight.plus(Duration.ofMinutes(20)));

        // 투표한 날의 11번째 판결이라 +2
        assertThat(fixture.points(member.id(), "VOTE")).isEqualTo(2);
    }

    @Test
    void 연결된_판결은_로그인_뒤_판결과_이어도_연속_판결로_세지_않는다() {
        Member member = fixture.member(false, DAY_1);
        TestPoll linked = poll();
        long browser = fixture.device();
        anonymousVote(linked, browser, DAY_1);
        link(member, browser, DAY_1.plus(Duration.ofMinutes(5)));

        for (int i = 1; i <= 4; i++) {
            loginVote(member, poll(), DAY_1.plus(Duration.ofMinutes(5L * i + 5)));
        }

        assertThat(fixture.points(member.id(), "VOTE_STREAK_5")).isZero();
        assertThat(fixture.badges(member.id())).doesNotContain(4L);
        // 로그인 뒤 한 건을 더 채우면 그때 연속 5건이다.
        loginVote(member, poll(), DAY_1.plus(Duration.ofMinutes(30)));
        assertThat(fixture.points(member.id(), "VOTE_STREAK_5")).isEqualTo(5);
    }

    @Test
    void 로그인_전에_마감된_사연이면_마감_결과를_계정에_연결한다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll poll = poll();
        Instant expires = DAY_1.minus(Duration.ofHours(1)).plus(Duration.ofDays(7));
        for (int i = 0; i < 9; i++) {
            fixture.insertVote(poll.id(), null, fixture.device(), 10, DAY_1);
        }
        long browser = fixture.device();
        anonymousVote(poll, browser, expires.minus(Duration.ofMinutes(10)));
        clock.set(expires.plus(Duration.ofMinutes(2)));
        finalizer.finalizePoll(poll.id());

        link(member, browser, expires.plus(Duration.ofMinutes(15)));

        assertThat(fixture.events(member.id(), "FINALIZED_MAJORITY")).isEqualTo(1);
    }

    @Test
    void 같은_계정이_두_기기에서_동시에_로그인해도_한_번만_연결한다() throws Exception {
        Member member = fixture.member(true, DAY_1);
        long phone = fixture.device();
        long laptop = fixture.device();
        TestPoll first = poll();
        TestPoll second = poll();
        anonymousVote(first, phone, DAY_1);
        anonymousVote(second, laptop, DAY_1);
        Instant login = DAY_1.plusSeconds(60);
        clock.set(login);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<?>> futures = new ArrayList<>();
            for (long device : List.of(phone, laptop)) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    credit.linkEligibleVote(member.id(), device, login);
                    return null;
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        }

        int linked = (voteMember(first, phone) == null ? 0 : 1) + (voteMember(second, laptop) == null ? 0 : 1);
        assertThat(linked).isEqualTo(1);
        assertThat(fixture.points(member.id(), "FIRST_VOTE")).isEqualTo(30);
    }

    @Test
    void 연결한_사연이_지워져_투표_id가_비어도_다시_연결하지_않는다() {
        Member member = fixture.member(true, DAY_1);
        anonymousVote(poll(), member.deviceId(), DAY_1);
        link(member, member.deviceId(), DAY_1.plusSeconds(60));
        // 사연이 파기되면 FK(ON DELETE SET NULL)로 연결 이벤트의 vote_id가 비워진다.
        db.update(
                "UPDATE server_event SET vote_id = NULL WHERE member_id = ? AND event_type = 'FIRST_VOTE_LINKED'",
                member.id());
        long newDevice = fixture.device();
        TestPoll next = poll();
        anonymousVote(next, newDevice, DAY_1.plus(Duration.ofHours(1)));

        link(member, newDevice, DAY_1.plus(Duration.ofHours(1)).plusSeconds(60));

        assertThat(voteMember(next, newDevice)).isNull();
        assertThat(fixture.points(member.id(), "FIRST_VOTE")).isEqualTo(30);
    }

    @Test
    void 글쓴이_계정이면_다른_기기에서_한_자기_사연의_익명_투표를_연결하지_않는다() {
        TestPoll own = fixture.poll(author, DAY_1.minus(Duration.ofHours(1)));
        long otherDevice = fixture.device();
        anonymousVote(own, otherDevice, DAY_1);

        link(author, otherDevice, DAY_1.plusSeconds(60));

        assertThat(voteMember(own, otherDevice)).isNull();
        assertThat(fixture.points(author.id(), "VOTE")).isZero();
    }

    @Test
    void 연결된_판결의_기타_의견은_탈퇴하면_지워지고_투표는_남는다() {
        Member member = fixture.member(true, DAY_1);
        TestPoll poll = poll();
        clock.set(DAY_1);
        votes.submit(
                poll.slug(),
                null,
                member.deviceId(),
                new SubmitVoteRequest(
                        InputMode.BUTTON, "A", null, List.of(poll.otherPublicId()), "저는 짜장면이 더 좋아요", false, null));
        link(member, member.deviceId(), DAY_1.plusSeconds(60));
        assertThat(opinionMembers(poll)).containsExactly(member.id());

        tx.executeWithoutResult(status -> members.deleteWithdrawnMember(member.id(), DAY_1.plusSeconds(120)));

        assertThat(opinionMembers(poll)).isEmpty();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM vote WHERE poll_id = ?", Long.class, poll.id()))
                .isEqualTo(1);
        assertThat(voteMember(poll, member.deviceId())).isNull();
    }

    private List<Long> opinionMembers(TestPoll poll) {
        return db.queryForList("SELECT member_id FROM other_opinion WHERE poll_id = ?", Long.class, poll.id());
    }
}
