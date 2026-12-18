package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.service.ModerationService;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.exception.VoteErrorCode;
import com.swyp.vs.vote.service.VoteSubmissionService;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 동시성 : 사연 수정과 첫 투표가 겹쳐도 둘 중 하나만 성공한다. 수정과 투표 모두 사연 행을 잠근 뒤 검사하므로,
 * 투표가 먼저면 수정은 투표가 있어 거절되고 수정이 먼저면 투표는 사라진 이유 선택지를 골라 거절된다.
 * 잠금이 빠지면 투표가 수정 전 이유로 저장된 채 내용이 바뀐다. 잠금을 확인하려고 테스트 트랜잭션 없이 실제로 커밋한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PollEditVoteRaceTest {

    private static final long AUTHOR = AiMemberFixture.ID;
    private static final int ROUNDS = 10;
    private static final List<ReasonOptionInput> NEW_REASONS = List.of(new ReasonOptionInput(Side.A, "새 이유", false));

    @Autowired
    private PollEditService editService;

    @Autowired
    private VoteSubmissionService voteService;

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
    private ThreadPoolTaskExecutor applicationTaskExecutor;

    @MockitoBean
    private AiTextClient client;

    @MockitoBean
    private ModerationService moderation;

    private final List<Long> pollIds = new ArrayList<>();
    private final List<Long> deviceIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
        when(moderation.checkForEdit(anyLong(), any(), any(), anyList()))
                .thenReturn(new RegistrationCheck(false, null));
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn("{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}");
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        awaitAsyncIdle();
        // 투표, 이유 선택지, 판결은 사연 삭제를 따라 지워진다. 투표가 기기를 참조하므로 사연을 먼저 지운다.
        pollIds.forEach(id -> jdbc.update("delete from poll where id = ?", id));
        deviceIds.forEach(id -> jdbc.update("delete from device where id = ?", id));
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 수정과_첫_투표가_동시에_오면_하나만_성공한다() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            Fixture fixture = createPoll();
            long voter = insertDevice();
            var vote = new SubmitVoteRequest(
                    InputMode.BUTTON, "A", null, List.of(fixture.reasonPublicId()), null, false, null);

            List<ErrorCode> errors = runTogether(
                    () -> editService.edit(
                            AUTHOR,
                            fixture.slug(),
                            new EditPollRequest("바뀐 제목", null, null, null, null, null, null, NEW_REASONS)),
                    () -> voteService.submit(fixture.slug(), null, voter, vote));

            ErrorCode editError = errors.get(0);
            ErrorCode voteError = errors.get(1);
            assertThat(editError == null ^ voteError == null)
                    .as("수정 오류 %s, 투표 오류 %s", editError, voteError)
                    .isTrue();
            if (editError == null) {
                assertThat(voteError).isEqualTo(VoteErrorCode.VOTE_INVALID_REQUEST);
                assertThat(count("select count(*) from vote where poll_id = ?", fixture.id()))
                        .isZero();
                assertThat(count("select revision from poll where id = ?", fixture.id()))
                        .isEqualTo(2);
            } else {
                assertThat(editError).isEqualTo(PollErrorCode.POLL_HAS_VOTES);
                assertThat(count("select revision from poll where id = ?", fixture.id()))
                        .isEqualTo(1);
                // 투표가 고른 이유가 수정으로 지워지지 않고 남아 있다.
                assertThat(count("select count(*) from vote_reason_option where poll_id = ?", fixture.id()))
                        .isEqualTo(1);
            }
        }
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

    /** 두 작업을 함께 시작하고 각각의 업무 오류를 순서대로 돌려준다. 성공은 null이다. */
    private static List<ErrorCode> runTogether(Callable<?> first, Callable<?> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (Callable<?> task : List.of(first, second)) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new AssertionError("동시 요청 시작 대기 시간 초과");
                    }
                    try {
                        task.call();
                        return null;
                    } catch (BusinessException e) {
                        return e.getErrorCode();
                    }
                }));
            }
            try {
                assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            List<ErrorCode> errors = new ArrayList<>();
            for (Future<ErrorCode> result : results) {
                try {
                    errors.add(result.get(60, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    throw new AssertionError("동시 요청 중 예상하지 못한 예외", e.getCause());
                }
            }
            return errors;
        }
    }

    private long count(String sql, long id) {
        return jdbc.queryForObject(sql, Long.class, id);
    }

    private long insertDevice() {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(
                connection -> {
                    PreparedStatement statement = connection.prepareStatement(
                            "insert into device (visitor_cookie_digest) values (unhex(sha2(?, 256)))",
                            Statement.RETURN_GENERATED_KEYS);
                    statement.setString(1, UUID.randomUUID().toString());
                    return statement;
                },
                keys);
        long id = keys.getKey().longValue();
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
