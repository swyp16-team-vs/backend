package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.poll.service.PollDeleteService;
import com.swyp.vs.poll.service.PollRegistrar;
import com.swyp.vs.poll.service.PollRegistrar.Registered;
import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointFixture.TestPoll;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 등록 포인트와 삭제 회수. 텍스트 검사는 등록 서비스 테스트가 다루므로 쓰기 트랜잭션을 바로 부른다. */
// 컨텍스트마다 MySQL 컨테이너가 떠서 PollCreateServiceTest와 같은 설정으로 컨텍스트를 공유한다. 그래서 실제 시계를 쓴다.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PollPointTest {

    @Autowired
    PollRegistrar registrar;

    @Autowired
    PollDeleteService deletes;

    @Autowired
    VoteSubmissionService votes;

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

    // 등록 커밋 뒤 AI 판결 생성이 외부를 부르지 않게 막는다.
    @MockitoBean
    private AiTextClient client;

    @MockitoBean
    private AlertNotifier notifier;

    PointFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new PointFixture(db, tx, members, polls, reasons, verdicts);
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private Registered register(Member author) {
        var request = new CreatePollRequest(
                "점심 메뉴", Category.DAILY, JudgeType.BINARY, PollDuration.HOURS_24, "짜장면", "짬뽕", "", List.of());
        return registrar.register(
                author.id(), author.deviceId(), author.id() + ":" + UUID.randomUUID(), new byte[32], request, null);
    }

    private String slug(Registered registered) {
        return registered.poll().getSlug();
    }

    @Test
    void 첫_사연은_70점_같은_날_두_번째는_20점_세_번째는_0점이다() {
        Member author = fixture.member(true, Instant.now());

        var first = register(author);
        var second = register(author);
        var third = register(author);

        assertThat(first.reward().earnedPoints()).isEqualTo(70);
        assertThat(second.reward().earnedPoints()).isEqualTo(20);
        assertThat(third.reward().earnedPoints()).isZero();
        assertThat(fixture.points(author.id())).isEqualTo(90);
    }

    @Test
    void 재가입_제한_회원의_첫_사연은_20점이다() {
        Member author = fixture.member(false, Instant.now());

        assertThat(register(author).reward().earnedPoints()).isEqualTo(20);
    }

    @Test
    void 다음_날에는_일반_등록_포인트를_다시_준다() {
        Member author = fixture.member(true, Instant.now());
        register(author);
        register(author);
        // 실제 시계를 쓰므로 시각을 옮기는 대신 오늘 받은 등록 포인트를 어제로 옮긴다.
        db.update("UPDATE point SET created_at = created_at - INTERVAL 1 DAY WHERE member_id = ?", author.id());

        assertThat(register(author).reward().earnedPoints()).isEqualTo(20);
    }

    @Test
    void 적립으로_100점을_넘으면_레벨업을_알린다() {
        Member author = fixture.member(true, Instant.now());
        Member other = fixture.member(true, Instant.now());
        TestPoll poll = fixture.poll(other, Instant.now().minusSeconds(3600));
        votes.submit(
                poll.slug(),
                new AuthenticatedMember(author.id(), author.deviceId()),
                author.deviceId(),
                new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null));

        var registered = register(author);

        assertThat(fixture.points(author.id())).isEqualTo(35 + 70);
        assertThat(registered.reward().levelUp()).isTrue();
        assertThat(fixture.level(author.id())).isEqualTo(2);
    }

    @Test
    void 첫_등록_응답에_첫_사연_뱃지가_해금되고_두_번째는_비어_있다() {
        Member author = fixture.member(true, Instant.now());

        var first = register(author);
        var second = register(author);

        assertThat(first.reward().unlockedBadges()).containsExactly(new UnlockedBadge(2, "첫 사연"));
        assertThat(second.reward().unlockedBadges()).isEmpty();
    }

    @Test
    void 다섯_번째_등록에_고민_많은_사람을_주고_삭제한_사연도_센다() {
        Member author = fixture.member(true, Instant.now());
        for (int i = 0; i < 4; i++) {
            deletes.delete(author.id(), slug(register(author)));
        }

        var fifth = register(author);

        assertThat(fifth.reward().unlockedBadges()).containsExactly(new UnlockedBadge(26, "고민 많은 사람"));
    }

    @Test
    void 삭제하면_일반_등록_포인트만_회수하고_첫_사연_보너스는_유지한다() {
        Member author = fixture.member(true, Instant.now());
        var registered = register(author);

        deletes.delete(author.id(), slug(registered));

        assertThat(fixture.points(author.id())).isEqualTo(50);
        assertThat(fixture.points(author.id(), "POLL_REGISTRATION_REVOKED")).isEqualTo(-20);
    }

    @Test
    void 설정값이_바뀌어도_실제로_지급한_만큼만_회수한다() {
        Member author = fixture.member(true, Instant.now());
        var registered = register(author);
        // 지급 당시 설정값이 15였던 상황을 원장 금액으로 재현한다.
        db.update(
                "UPDATE point SET delta = 15 WHERE poll_id = ? AND action_type = 'POLL_REGISTRATION'",
                registered.poll().getId());

        deletes.delete(author.id(), slug(registered));

        assertThat(fixture.points(author.id(), "POLL_REGISTRATION_REVOKED")).isEqualTo(-15);
        assertThat(fixture.points(author.id())).isEqualTo(50);
    }

    @Test
    void 일반_등록_포인트를_받지_않은_사연은_삭제해도_회수하지_않는다() {
        Member author = fixture.member(true, Instant.now());
        register(author);
        register(author);
        var third = register(author);

        deletes.delete(author.id(), slug(third));

        assertThat(fixture.points(author.id())).isEqualTo(90);
        assertThat(fixture.rows(author.id(), "POLL_REGISTRATION_REVOKED")).isZero();
    }

    @Test
    void 회수해도_그날_일반_등록_한도는_돌아오지_않는다() {
        Member author = fixture.member(true, Instant.now());
        register(author);
        var second = register(author);
        deletes.delete(author.id(), slug(second));

        assertThat(register(author).reward().earnedPoints()).isZero();
    }

    @Test
    void 같은_사연을_여러_번_삭제해도_회수는_한_번이다() {
        Member author = fixture.member(true, Instant.now());
        var registered = register(author);

        deletes.delete(author.id(), slug(registered));
        deletes.delete(author.id(), slug(registered));

        assertThat(fixture.rows(author.id(), "POLL_REGISTRATION_REVOKED")).isEqualTo(1);
    }

    @Test
    void 같은_사연을_동시에_삭제해도_회수는_한_번이다() throws Exception {
        Member author = fixture.member(true, Instant.now());
        String slug = slug(register(author));

        runConcurrently(8, () -> deletes.delete(author.id(), slug));

        assertThat(fixture.rows(author.id(), "POLL_REGISTRATION_REVOKED")).isEqualTo(1);
        assertThat(fixture.points(author.id())).isEqualTo(50);
    }

    @Test
    void 같은_회원의_사연_등록과_투표가_동시에_와도_교착_없이_모두_적립된다() throws Exception {
        Member member = fixture.member(true, Instant.now());
        Member other = fixture.member(true, Instant.now());
        List<TestPoll> targets = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            targets.add(fixture.poll(other, Instant.now().minusSeconds(3600)));
        }
        List<Runnable> tasks = new ArrayList<>();
        tasks.add(() -> register(member));
        tasks.add(() -> register(member));
        for (TestPoll poll : targets) {
            tasks.add(() -> votes.submit(
                    poll.slug(),
                    new AuthenticatedMember(member.id(), member.deviceId()),
                    member.deviceId(),
                    new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(), null, false, null)));
        }

        runAll(tasks);

        // 사연 70 + 20, 판결 첫 30 + 기본 5 x 4
        assertThat(fixture.points(member.id())).isEqualTo(90 + 30 + 20);
    }

    private void runConcurrently(int threads, Runnable task) throws Exception {
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(task);
        }
        runAll(tasks);
    }

    private void runAll(List<Runnable> tasks) throws Exception {
        var ready = new CountDownLatch(tasks.size());
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(tasks.size());
        List<Future<Void>> results = new ArrayList<>();
        try {
            for (Runnable task : tasks) {
                Callable<Void> call = () -> {
                    ready.countDown();
                    start.await();
                    task.run();
                    return null;
                };
                results.add(pool.submit(call));
            }
            ready.await();
            start.countDown();
            for (Future<Void> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
