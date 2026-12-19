package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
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
class AiVerdictRecoveryTest {

    private static final String BINARY_A = "{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}";

    @Autowired
    private AiVerdictRecovery recovery;

    @Autowired
    private AiVerdictGenerator generator;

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

    @BeforeEach
    void cleanDatabase() {
        // 재처리는 멈춘 판결 전체를 조회하므로 다른 테스트가 남긴 판결이 섞이지 않게 한다.
        DatabaseCleaner.clean(jdbc);
    }

    @AfterEach
    void deletePoll() {
        jdbc.update("delete from ai_verdict where poll_id = ?", pollId);
        jdbc.update("delete from poll where id = ?", pollId);
    }

    @Test
    void 멈춘_PENDING을_다시_생성한다() {
        createVerdict(1, false, 2);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);

        recovery.recoverStalled();

        assertThat(row()).containsEntry("status", "READY").containsEntry("attempt_count", 2);
    }

    @Test
    void 방금_요청한_시도는_건드리지_않는다() {
        createVerdict(1, false, 0);

        recovery.recoverStalled();

        assertThat(row()).containsEntry("status", "PENDING").containsEntry("attempt_count", 1);
        verify(client, never()).generateJson(any());
    }

    @Test
    void 멈춘_수동_시도는_다시_부르지_않고_FAILED로_끝낸다() {
        createVerdict(2, true, 5);

        recovery.recoverStalled();

        // 시도 횟수는 그대로라 남은 횟수가 있으면 사용자가 다시 요청할 수 있다.
        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempt_count", 2);
        verify(client, never()).generateJson(any());
    }

    @Test
    void 방금_요청한_수동_시도는_유지한다() {
        createVerdict(2, true, 0);

        recovery.recoverStalled();

        assertThat(row()).containsEntry("status", "PENDING");
    }

    @Test
    void 선점한_뒤_다른_시도가_시작됐으면_이전_작업은_생성하지_않는다() {
        createVerdict(3, false, 0);

        generator.generate(pollId, 2);

        assertThat(row()).containsEntry("status", "PENDING").containsEntry("attempt_count", 3);
        verify(client, never()).generateJson(any());
    }

    @Test
    void 시도를_다_쓴_멈춘_시도는_FAILED로_끝낸다() {
        createVerdict(5, false, 5);

        recovery.recoverStalled();

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempt_count", 5);
        verify(client, never()).generateJson(any());
    }

    /**
     * 선점 UPDATE에서 읽은 attempt_count와 requested_at 조건을 빼면 같은 행을 여러 스레드가 연달아 선점해 AI를 중복 호출한다.
     * 동시성 : 조건부 UPDATE로 한 곳만 선점하는 구조를 지키는 테스트다.
     */
    @Test
    void 여러_인스턴스가_동시에_잡아도_한_번만_생성한다() throws Exception {
        createVerdict(1, false, 2);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);

        // 같은 행을 10개 스레드가 동시에 재처리 시도
        int threads = 10;
        var start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    recovery.recoverStalled();
                    return null;
                }));
            }
            start.countDown();
        }
        for (Future<?> future : futures) {
            future.get();
        }

        verify(client, times(1)).generateJson(any());
        assertThat(row()).containsEntry("attempt_count", 2);
    }

    @Test
    void 재처리도_재시도_대상_실패면_다음_시도까지만_한다() {
        createVerdict(3, false, 2);
        when(client.generateJson(any())).thenThrow(new AiCallException("timeout", true));

        recovery.recoverStalled();

        // 선점으로 4회, 같은 실행의 재시도로 5회
        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempt_count", 5);
        verify(client, times(2)).generateJson(any());
    }

    private void createVerdict(int attempt, boolean manual, int minutesAgo) {
        transactions.executeWithoutResult(status -> {
            Instant now = Instant.now();
            Poll poll = polls.save(Poll.create(
                    null,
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
        });
        jdbc.update(
                "update ai_verdict set attempt_count = ?, manual_attempt = ?, requested_at = ? where poll_id = ?",
                attempt,
                manual,
                LocalDateTime.now(ZoneOffset.UTC).minusMinutes(minutesAgo),
                pollId);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from ai_verdict where poll_id = ?", pollId);
    }
}
