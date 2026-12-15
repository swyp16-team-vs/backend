package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.dto.response.AiVerdictRetryResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AiVerdictRetryServiceTest {

    private static final long AUTHOR = AiMemberFixture.ID;
    private static final String BINARY_A = "{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}";

    @Autowired
    private AiVerdictRetryService service;

    @Autowired
    private PollRepository polls;

    @Autowired
    private AiVerdictRepository verdicts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private AiTextClient client;

    private Long pollId;
    private String slug;

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
        transactions.executeWithoutResult(status -> {
            Instant now = Instant.now();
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
                    now));
            verdicts.save(AiVerdict.pending(poll, now));
            pollId = poll.getId();
            slug = poll.getSlug();
        });
        jdbc.update("update ai_verdict set status = 'FAILED' where poll_id = ?", pollId);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from ai_verdict where poll_id = ?", pollId);
        jdbc.update("delete from poll where id = ?", pollId);
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 실패한_판결을_수동으로_다시_시작하고_비동기로_한_번만_생성한다() {
        AiVerdictRetryResponse response = service.retry(AUTHOR, slug);

        assertThat(response.aiVerdictStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(response.remainingRetries()).isEqualTo(2);
        verify(client, timeout(5000)).generateJson(any());
        awaitStatus("READY");
        assertThat(row())
                .containsEntry("attempt_count", 2)
                .containsEntry("manual_retry_count", 1)
                .containsEntry("manual_attempt", true);
        verify(client, times(1)).generateJson(any());
    }

    /**
     * 사연 행과 판결 행을 잠그지 않으면 같은 FAILED 판결을 여러 요청이 동시에 다시 시작해 AI를 중복 호출한다.
     * 동시성 : 잠금으로 순서대로 처리하는 구조를 지키는 테스트다.
     */
    @Test
    void 동시에_눌러도_횟수는_한_번만_차감하고_한_번만_생성한다() throws Exception {
        // 모든 요청이 끝나기 전에 생성이 끝나 READY가 되면 늦은 요청은 정상적으로 거절되므로, 요청이 끝날 때까지 생성을 붙잡아 둔다.
        var generationGate = new CountDownLatch(1);
        when(client.generateJson(any())).thenAnswer(invocation -> {
            generationGate.await();
            return BINARY_A;
        });

        int threads = 10;
        var start = new CountDownLatch(1);
        List<Future<AiVerdictRetryResponse>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return service.retry(AUTHOR, slug);
                }));
            }
            start.countDown();
        }
        for (Future<AiVerdictRetryResponse> future : futures) {
            assertThat(future.get().remainingRetries()).isEqualTo(2);
        }
        generationGate.countDown();

        verify(client, timeout(5000)).generateJson(any());
        awaitStatus("READY");
        assertThat(row()).containsEntry("attempt_count", 2).containsEntry("manual_retry_count", 1);
        verify(client, times(1)).generateJson(any());
    }

    @Test
    void 이미_PENDING이면_횟수를_차감하지_않고_같은_응답을_준다() {
        jdbc.update(
                "update ai_verdict set status = 'PENDING', manual_retry_count = 1, attempt_count = 2 where poll_id = ?",
                pollId);

        AiVerdictRetryResponse response = service.retry(AUTHOR, slug);

        assertThat(response.remainingRetries()).isEqualTo(2);
        assertThat(row()).containsEntry("attempt_count", 2).containsEntry("manual_retry_count", 1);
        verify(client, never()).generateJson(any());
    }

    @Test
    void 남은_횟수는_수동_상한과_전체_상한_중_작은_쪽이다() {
        jdbc.update("update ai_verdict set attempt_count = 4 where poll_id = ?", pollId);

        assertThat(service.retry(AUTHOR, slug).remainingRetries()).isZero();
        awaitStatus("READY");
    }

    @Test
    void 거절_조건() {
        assertRejected(1L, slug, PollErrorCode.POLL_NOT_AUTHOR);
        assertRejected(AUTHOR, "없는-slug", PollErrorCode.POLL_NOT_FOUND);

        jdbc.update("update ai_verdict set manual_retry_count = 3, attempt_count = 4 where poll_id = ?", pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.AI_VERDICT_RETRY_LIMIT_EXCEEDED);

        jdbc.update("update ai_verdict set manual_retry_count = 1, attempt_count = 5 where poll_id = ?", pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.AI_VERDICT_ATTEMPTS_EXHAUSTED);

        jdbc.update("update ai_verdict set retry_excluded = true where poll_id = ?", pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.AI_VERDICT_NOT_RETRYABLE);
        jdbc.update("update ai_verdict set retry_excluded = false where poll_id = ?", pollId);

        jdbc.update("update poll set visibility = 'HIDDEN' where id = ?", pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.AI_VERDICT_NOT_RETRYABLE);

        jdbc.update("update poll set visibility = 'DELETED', deleted_at = ? where id = ?", past(), pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.POLL_DELETED);

        jdbc.update(
                "update poll set visibility = 'PUBLIC', deleted_at = null, created_at = ?, expires_at = ? where id = ?",
                past().minusMinutes(1),
                past(),
                pollId);
        assertRejected(AUTHOR, slug, PollErrorCode.POLL_ALREADY_CLOSED);

        verify(client, never()).generateJson(any());
    }

    @Test
    void 이미_READY면_다시_시도할_수_없다() {
        jdbc.update(
                "update ai_verdict set status = 'READY', decision_value = 10, body = 'x', model = 'm', prompt_version = 'v', generated_at = ? where poll_id = ?",
                past(),
                pollId);

        assertRejected(AUTHOR, slug, PollErrorCode.AI_VERDICT_NOT_RETRYABLE);
    }

    private void assertRejected(long memberId, String target, ErrorCode expected) {
        assertThatThrownBy(() -> service.retry(memberId, target))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private static LocalDateTime past() {
        return LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
    }

    private void awaitStatus(String expected) {
        Instant deadline = Instant.now().plusSeconds(5);
        while (!expected.equals(row().get("status")) && Instant.now().isBefore(deadline)) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        assertThat(row()).containsEntry("status", expected);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from ai_verdict where poll_id = ?", pollId);
    }
}
