package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionTemplate;

/** 남의 투표로 글쓴이가 받는 포인트(공유 유입 +2, 10표 달성 +10)와 공유 메신저. 모두 투표 커밋 뒤 비동기로 준다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class AuthorRewardTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant DAY_1 =
            LocalDate.of(2026, 12, 1).atTime(9, 0).atZone(KST).toInstant();
    private static final int THREADS = 15;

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

    @Autowired
    ThreadPoolTaskExecutor applicationTaskExecutor;

    PointFixture fixture;
    Member author;
    TestPoll poll;

    @BeforeEach
    void setUp() {
        fixture = new PointFixture(db, tx, members, polls, reasons, verdicts);
        clock.set(DAY_1);
        author = fixture.member(true, DAY_1);
        poll = fixture.poll(author, DAY_1.minus(Duration.ofHours(1)));
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private static SubmitVoteRequest request(String ref) {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, ref);
    }

    private void anonymousVote(TestPoll target, String ref) {
        votes.submit(target.slug(), null, fixture.device(), request(ref));
    }

    private void loginVote(Member voter, TestPoll target, String ref) {
        votes.submit(
                target.slug(), new AuthenticatedMember(voter.id(), voter.deviceId()), voter.deviceId(), request(ref));
    }

    @Test
    void 익명_공유자_링크로_들어온_익명_투표도_글쓴이에게_2점을_준다() {
        String ref = fixture.shareLink(poll.id(), null, fixture.device());

        anonymousVote(poll, ref);

        awaitRewards();
        assertThat(fixture.points(author.id(), "SHARE_INFLOW")).isEqualTo(2);
    }

    @Test
    void 공유_링크가_없거나_다른_사연의_링크면_주지_않는다() {
        TestPoll other = fixture.poll(author, DAY_1.minus(Duration.ofHours(1)));
        String otherRef = fixture.shareLink(other.id(), null, fixture.device());

        anonymousVote(poll, null);
        anonymousVote(poll, otherRef);

        awaitRewards();
        assertThat(fixture.points(author.id(), "SHARE_INFLOW")).isZero();
    }

    @Test
    void 공유자_본인_기기나_계정의_투표는_글쓴이_보상과_공유_메신저에서_뺀다() {
        Member sharer = fixture.member(true, DAY_1);
        String ref = fixture.shareLink(poll.id(), sharer.id(), sharer.deviceId());
        TestPoll second = fixture.poll(author, DAY_1.minus(Duration.ofHours(1)));
        String secondRef = fixture.shareLink(second.id(), sharer.id(), sharer.deviceId());

        // 공유자 기기의 익명 투표, 공유자 계정의 다른 기기 투표
        votes.submit(poll.slug(), null, sharer.deviceId(), request(ref));
        long otherDevice = fixture.device();
        votes.submit(second.slug(), new AuthenticatedMember(sharer.id(), otherDevice), otherDevice, request(secondRef));

        awaitRewards();
        assertThat(fixture.points(author.id(), "SHARE_INFLOW")).isZero();
        assertThat(fixture.events(sharer.id(), "SHARE_INFLOW")).isZero();
    }

    @Test
    void 공유_유입_포인트는_사연당_10건까지만_준다() {
        String ref = fixture.shareLink(poll.id(), null, fixture.device());

        for (int i = 0; i < 11; i++) {
            anonymousVote(poll, ref);
        }

        awaitRewards();
        assertThat(fixture.points(author.id(), "SHARE_INFLOW")).isEqualTo(20);
    }

    @Test
    void 로그인_공유자의_링크_유입이_여러_사연_합쳐_10표가_되면_공유_메신저를_주고_익명_투표자도_센다() {
        Member sharer = fixture.member(true, DAY_1);
        String ref = fixture.shareLink(poll.id(), sharer.id(), sharer.deviceId());
        fixture.priorEvents(sharer.id(), "SHARE_INFLOW", 9);

        anonymousVote(poll, ref);

        awaitRewards();
        assertThat(fixture.events(sharer.id(), "SHARE_INFLOW")).isEqualTo(10);
        assertThat(fixture.badges(sharer.id())).contains(25L);
    }

    @Test
    void 사연이_10표에_처음_닿으면_글쓴이에게_10점을_한_번_준다() {
        for (int i = 0; i < 9; i++) {
            fixture.insertVote(poll.id(), null, fixture.device(), 10, DAY_1);
        }
        Member voter = fixture.member(true, DAY_1);

        loginVote(voter, poll, null);
        anonymousVote(poll, null);

        awaitRewards();
        assertThat(fixture.points(author.id(), "POLL_VOTES_10")).isEqualTo(10);
        assertThat(fixture.rows(author.id(), "POLL_VOTES_10")).isEqualTo(1);
    }

    @Test
    void 동시에_15표가_공유_링크로_들어와도_공유_유입_포인트는_10건이다() throws Exception {
        String ref = fixture.shareLink(poll.id(), null, fixture.device());
        List<Long> devices = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            devices.add(fixture.device());
        }
        var next = new java.util.concurrent.atomic.AtomicInteger();

        concurrently(THREADS, () -> {
            votes.submit(poll.slug(), null, devices.get(next.getAndIncrement()), request(ref));
            return null;
        });

        awaitRewards();
        assertThat(fixture.rows(author.id(), "SHARE_INFLOW")).isEqualTo(10);
        assertThat(fixture.rows(author.id(), "POLL_VOTES_10")).isEqualTo(1);
    }

    @Test
    void 두_회원이_서로의_사연에_동시에_공유_투표해도_교착_없이_모두_저장된다() throws Exception {
        int pairs = 6;
        List<Member> left = new ArrayList<>();
        List<Member> right = new ArrayList<>();
        List<TestPoll> leftPolls = new ArrayList<>();
        List<TestPoll> rightPolls = new ArrayList<>();
        List<String> leftRefs = new ArrayList<>();
        List<String> rightRefs = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            Member l = fixture.member(true, DAY_1);
            Member r = fixture.member(true, DAY_1);
            TestPoll lp = fixture.poll(l, DAY_1.minus(Duration.ofHours(1)));
            TestPoll rp = fixture.poll(r, DAY_1.minus(Duration.ofHours(1)));
            left.add(l);
            right.add(r);
            leftPolls.add(lp);
            rightPolls.add(rp);
            // 서로가 서로의 사연을 공유한 링크로 들어온다.
            leftRefs.add(fixture.shareLink(lp.id(), r.id(), r.deviceId()));
            rightRefs.add(fixture.shareLink(rp.id(), l.id(), l.deviceId()));
        }
        int voteCount = pairs * 2;

        var voters = new ArrayList<Member>(voteCount);
        for (int i = 0; i < voteCount; i++) {
            voters.add(fixture.member(true, DAY_1));
        }

        var next = new java.util.concurrent.atomic.AtomicInteger();

        concurrently(voteCount, () -> {
            int n = next.getAndIncrement();
            int i = n / 2;
            Member voter = voters.get(n);

            if (n % 2 == 0) {
                loginVote(voter, rightPolls.get(i), rightRefs.get(i));
            } else {
                loginVote(voter, leftPolls.get(i), leftRefs.get(i));
            }
            return null;
        });

        awaitRewards();
        for (int i = 0; i < pairs; i++) {
            assertThat(fixture.points(left.get(i).id(), "SHARE_INFLOW")).isEqualTo(2);
            assertThat(fixture.points(right.get(i).id(), "SHARE_INFLOW")).isEqualTo(2);
            assertThat(fixture.events(left.get(i).id(), "SHARE_INFLOW")).isEqualTo(1);
            assertThat(fixture.events(right.get(i).id(), "SHARE_INFLOW")).isEqualTo(1);
        }
    }

    @Test
    void 글쓴이_회원_행이_잠겨_있어도_투표는_기다리지_않고_보상은_잠금이_풀린_뒤_준다() throws Exception {
        // 사연 수정이 사연 → 글쓴이 순으로 잠그는 동안 첫 투표가 들어오는 상황. 투표가 글쓴이 행을 기다리면 서로 막힌다.
        Member voter = fixture.member(true, DAY_1);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<?> holder = pool.submit(() -> tx.executeWithoutResult(status -> {
                db.queryForObject("SELECT id FROM member WHERE id = ? FOR UPDATE", Long.class, author.id());
                locked.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            try {
                String ref = fixture.shareLink(poll.id(), null, fixture.device());
                assertTimeoutPreemptively(Duration.ofSeconds(10), () -> loginVote(voter, poll, ref));
            } finally {
                release.countDown();
            }
            holder.get(30, TimeUnit.SECONDS);
        }

        awaitRewards();
        assertThat(fixture.points(author.id(), "SHARE_INFLOW")).isEqualTo(2);
    }

    /** 커밋 뒤 비동기로 넘긴 보상 처리가 모두 끝날 때까지 기다린다. */
    private void awaitRewards() {
        var executor = applicationTaskExecutor.getThreadPoolExecutor();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (executor.getCompletedTaskCount() < executor.getTaskCount() && System.nanoTime() < deadline) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        assertThat(executor.getCompletedTaskCount()).isEqualTo(executor.getTaskCount());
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
