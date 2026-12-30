package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.service.MutableClockConfig.MutableClock;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointFixture.TestPoll;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 판결, 공유, 인기 사연가 뱃지. 임계값 직전까지는 이벤트를 직접 넣고, 마지막 한 표만 실제 투표로 보낸다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class BadgeAwardTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 2);
    private static final Instant NOON = DAY.atTime(12, 0).atZone(KST).toInstant();
    private static final String OPINION = "A 쪽이 조금 더 현실적이라고 생각해요.";
    private static final int THREADS = 8;

    @Autowired
    VoteSubmissionService votes;

    @Autowired
    BadgeAwarder awarder;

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
        clock.set(NOON);
        author = fixture.member(true, NOON);
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private TestPoll poll(Category category) {
        return fixture.poll(author, NOON.minus(Duration.ofDays(1)), category);
    }

    private void vote(Member voter, TestPoll poll, SubmitVoteRequest request) {
        votes.submit(poll.slug(), new AuthenticatedMember(voter.id(), voter.deviceId()), voter.deviceId(), request);
    }

    private void vote(Member voter, TestPoll poll) {
        vote(voter, poll, plain());
    }

    private static SubmitVoteRequest plain() {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null);
    }

    private static Instant kst(LocalTime time) {
        return DAY.atTime(time).atZone(KST).toInstant();
    }

    @Test
    void 첫_로그인_판결에_첫_판결_뱃지를_준다() {
        Member voter = fixture.member(true, NOON);

        vote(voter, poll(Category.DAILY));

        assertThat(fixture.badges(voter.id())).containsExactly(1L);
    }

    @Test
    void 누적_100번째_판결에_열혈_배심원을_준다() {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 98, "FRIEND", false, false, false, NOON.minus(Duration.ofDays(1)));

        vote(voter, poll(Category.DAILY));
        assertThat(fixture.badges(voter.id())).doesNotContain(5L);

        vote(voter, poll(Category.DAILY));
        assertThat(fixture.badges(voter.id())).contains(5L);
    }

    @Test
    void 근거_장인은_이유를_여러_개_골라도_투표_한_건으로_센다() {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 8, "FRIEND", false, true, false, NOON.minus(Duration.ofDays(1)));
        TestPoll first = poll(Category.DAILY);
        TestPoll second = poll(Category.DAILY);
        var twoReasons = new SubmitVoteRequest(
                InputMode.BUTTON,
                "A",
                null,
                List.of(first.reasonPublicId(), first.otherPublicId()),
                OPINION,
                false,
                null);

        vote(voter, first, twoReasons);
        assertThat(fixture.badges(voter.id())).doesNotContain(7L);

        vote(
                voter,
                second,
                new SubmitVoteRequest(
                        InputMode.BUTTON, "A", null, List.of(second.reasonPublicId()), null, false, null));
        assertThat(fixture.badges(voter.id())).contains(7L);
    }

    @Test
    void 전문_읽기_8번이면_꼼꼼_배심원_기타_의견_10번이면_한마디_장인을_준다() {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 7, "FRIEND", true, false, false, NOON.minus(Duration.ofDays(1)));
        fixture.priorVotes(voter, 9, "FRIEND", false, true, true, NOON.minus(Duration.ofDays(1)));
        TestPoll poll = poll(Category.DAILY);
        var request =
                new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(poll.otherPublicId()), OPINION, true, null);

        vote(voter, poll, request);

        assertThat(fixture.badges(voter.id())).contains(8L, 9L);
    }

    @Test
    void 같은_카테고리_30번째_판결에_카테고리_뱃지를_주고_다른_카테고리는_주지_않는다() {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 29, "DAILY", false, false, false, NOON.minus(Duration.ofDays(1)));
        fixture.priorVotes(voter, 29, "FRIEND", false, false, false, NOON.minus(Duration.ofDays(1)));

        vote(voter, poll(Category.DAILY));

        assertThat(fixture.badges(voter.id())).contains(20L).doesNotContain(15L);
    }

    @ParameterizedTest
    @CsvSource({"HOBBY, 27", "HUMOR, 28"})
    void 취미와_유머도_30번째_판결에_카테고리_뱃지를_준다(Category category, long badgeId) {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 28, category.name(), false, false, false, NOON.minus(Duration.ofDays(1)));

        vote(voter, poll(category));
        assertThat(fixture.badges(voter.id())).doesNotContain(badgeId);

        vote(voter, poll(category));
        assertThat(fixture.badges(voter.id())).contains(badgeId);
    }

    @Test
    void 기타는_30번_판결해도_카테고리_뱃지_없이_투표된다() {
        Member voter = fixture.member(true, NOON);
        fixture.priorVotes(voter, 29, "ETC", false, false, false, NOON.minus(Duration.ofDays(1)));

        vote(voter, poll(Category.ETC));

        assertThat(fixture.badges(voter.id())).containsExactly(1L);
    }

    @Test
    void 기타를_뺀_여덟_카테고리를_모두_판결하면_올라운더를_준다() {
        Member voter = fixture.member(true, NOON);
        for (String category : List.of("FRIEND", "LOVE", "FAMILY", "SCHOOL", "WORK", "HOBBY")) {
            fixture.priorVotes(voter, 1, category, false, false, false, NOON.minus(Duration.ofDays(1)));
        }

        vote(voter, poll(Category.DAILY));
        vote(voter, poll(Category.ETC));
        assertThat(fixture.badges(voter.id())).doesNotContain(21L);

        vote(voter, poll(Category.HUMOR));
        assertThat(fixture.badges(voter.id())).contains(21L);
    }

    @Test
    void 새벽_판사는_KST_5시_전까지만_센다() {
        Member before = fixture.member(true, NOON);
        Member after = fixture.member(true, NOON);
        fixture.priorVotes(before, 9, "FRIEND", false, false, false, kst(LocalTime.MIDNIGHT));
        fixture.priorVotes(after, 9, "FRIEND", false, false, false, kst(LocalTime.MIDNIGHT));

        clock.set(kst(LocalTime.of(4, 59, 59)));
        vote(before, poll(Category.DAILY));
        clock.set(kst(LocalTime.of(5, 0)));
        vote(after, poll(Category.DAILY));

        assertThat(fixture.badges(before.id())).contains(23L);
        assertThat(fixture.badges(after.id())).doesNotContain(23L);
    }

    @Test
    void 하루_31번째_판결로_연속_5건을_채워도_포인트는_없지만_몰입_배심원은_준다() {
        Member voter = fixture.member(false, NOON);
        clock.set(DAY.atStartOfDay(KST).toInstant());
        List<TestPoll> targets = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            targets.add(poll(Category.DAILY));
        }
        // 27건은 31분씩 띄워 연속이 생기지 않게 하고, 27~31번째를 1분 간격으로 붙여 31번째가 연속 5건째가 되게 한다.
        for (int i = 0; i < 31; i++) {
            clock.set(clock.instant().plus(Duration.ofMinutes(i < 27 ? 31 : 1)));
            vote(voter, targets.get(i));
        }

        assertThat(fixture.rows(voter.id(), "VOTE_STREAK_5")).isZero();
        assertThat(fixture.badges(voter.id())).contains(4L);
    }

    @Test
    void 이미_가진_뱃지는_다시_해금으로_돌려주지_않는다() {
        Member voter = fixture.member(true, NOON);
        vote(voter, poll(Category.DAILY));

        List<UnlockedBadge> again =
                tx.execute(status -> awarder.awardForVote(voter.id(), "DAILY", List.of(NOON), NOON));

        assertThat(again).isEmpty();
        assertThat(fixture.badges(voter.id())).containsExactly(1L);
    }

    @Test
    void 첫_공유는_한_번만_해금된다() {
        Member sharer = fixture.member(true, NOON);

        assertThat(awarder.awardFirstShare(sharer.id())).containsExactly(new UnlockedBadge(3, "첫 공유"));
        assertThat(awarder.awardFirstShare(sharer.id())).isEmpty();
    }

    @Test
    void 같은_회원의_동시_요청에도_뱃지는_한_행만_저장되고_한_요청만_해금을_받는다() throws Exception {
        Member sharer = fixture.member(true, NOON);

        List<List<UnlockedBadge>> results = concurrently(() -> awarder.awardFirstShare(sharer.id()));

        assertThat(results.stream().mapToInt(List::size).sum()).isEqualTo(1);
        assertThat(fixture.badges(sharer.id())).containsExactly(3L);
    }

    @Test
    void 사연이_30표를_받으면_커밋_뒤_글쓴이에게_인기_사연가를_주고_비로그인_투표도_센다() throws Exception {
        TestPoll poll = poll(Category.DAILY);
        for (int i = 0; i < 29; i++) {
            db.update(
                    "INSERT INTO vote (device_id, poll_id, decision_value, input_mode) VALUES (?, ?, 10, 'BUTTON')",
                    newDevice(),
                    poll.id());
        }
        assertThat(fixture.badges(author.id())).doesNotContain(24L);

        votes.submit(poll.slug(), null, newDevice(), plain());

        // 인기 사연가는 커밋 뒤 비동기로 준다.
        awaitBadge(author.id(), 24L);
    }

    @Test
    void V16_백필은_열이_생기기_전_투표_이벤트를_원본_투표로_채운다() throws Exception {
        Member voter = fixture.member(true, NOON);
        TestPoll poll = poll(Category.FRIEND);
        var request =
                new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(poll.otherPublicId()), OPINION, true, null);
        vote(voter, poll, request);
        // 열이 생기기 전 기록을 재현한다.
        db.update(
                "UPDATE server_event SET category = NULL, read_full = NULL, reason_selected = NULL, other_opinion = NULL"
                        + " WHERE member_id = ? AND event_type = 'VOTE_SUBMITTED'",
                voter.id());

        String migration =
                Files.readString(Path.of("src/main/resources/db/migration/V16__add_vote_facts_to_server_event.sql"));
        db.update(migration.substring(migration.indexOf("UPDATE server_event")).replace(";", ""));

        var row = db.queryForMap(
                "SELECT category, read_full, reason_selected, other_opinion FROM server_event"
                        + " WHERE member_id = ? AND event_type = 'VOTE_SUBMITTED'",
                voter.id());
        assertThat(row.get("category")).isEqualTo("FRIEND");
        assertThat(row.get("read_full")).isEqualTo(true);
        assertThat(row.get("reason_selected")).isEqualTo(true);
        assertThat(row.get("other_opinion")).isEqualTo(true);
    }

    private void awaitBadge(long memberId, long badgeId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!fixture.badges(memberId).contains(badgeId) && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(fixture.badges(memberId)).contains(badgeId);
    }

    private long newDevice() {
        String key = UUID.randomUUID().toString();
        db.update("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", key);
        return db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
    }

    private <T> List<T> concurrently(java.util.concurrent.Callable<T> action) throws Exception {
        var ready = new CountDownLatch(THREADS);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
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
