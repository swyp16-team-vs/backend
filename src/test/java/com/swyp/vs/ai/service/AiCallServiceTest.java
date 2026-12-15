package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AiCallServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final long ID = AiMemberFixture.ID;

    @Autowired
    private AiCallService aiCallService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void createMember() {
        AiMemberFixture.create(jdbc);
    }

    @AfterEach
    void deleteMember() {
        AiMemberFixture.delete(jdbc);
    }

    /**
     * 잠금보다 먼저 일반 조회를 하면 REPEATABLE READ 스냅샷이 잠금 전에 고정되어, 잠금을 얻은 뒤에도 앞선 요청이 커밋한 기록을 세지 못하고 15회를 넘긴다.
     * 동시성 : 잠금을 첫 조회로 두는 구조를 지키는 테스트다.
     */
    @Test
    void 동시에_요청해도_하루_15회를_넘지_않는다() throws Exception {
        insertCalls(14, "READY", today());

        // 10개 스레드에서 같은 회원의 예약 요청을 동시에 시도
        int threads = 10;
        var start = new CountDownLatch(1);
        List<Future<ReasonCallSlot>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return aiCallService.reserveReason(ID, null);
                }));
            }
            start.countDown();
        }

        // 동시 예약 요청 중 1건만 성공하고, DB 기록이 일일 한도인 15건인지 검증
        int succeeded = 0;
        for (Future<ReasonCallSlot> future : futures) {
            try {
                future.get();
                succeeded++;
            } catch (ExecutionException exception) {
                assertThat(exception.getCause()).isInstanceOf(BusinessException.class);
            }
        }
        assertThat(succeeded).isEqualTo(1);
        assertThat(callCount()).isEqualTo(15);
    }

    @Test
    void 실패는_15회에_세지_않고_10회까지_허용한다() {
        insertCalls(9, "FAILED", today());

        ReasonCallSlot slot = aiCallService.reserveReason(ID, null);
        aiCallService.fail(slot.callId());

        assertThat(slot.remainingToday()).isEqualTo(14);
        assertThatThrownBy(() -> aiCallService.reserveReason(ID, null)).isInstanceOf(BusinessException.class);
    }

    /**
     * 실패만 세면 실패 9건에서 동시 요청 2건이 모두 통과하고, 둘 다 실패해 하루 실패가 11건이 된다.
     * 동시성 : 진행 중인 예약도 실패 상한에 함께 센다. (failureBudgetUsed = FAILED + PENDING)
     */
    @Test
    void 동시에_요청해도_실패_상한_10회를_넘을_예약이_없다() throws Exception {
        insertCalls(9, "FAILED", today());

        var start = new CountDownLatch(1);
        List<Future<ReasonCallSlot>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return aiCallService.reserveReason(ID, null);
                }));
            }
            start.countDown();
        }

        int succeeded = 0;
        for (Future<ReasonCallSlot> future : futures) {
            try {
                future.get();
                succeeded++;
            } catch (ExecutionException exception) {
                assertThat(exception.getCause()).isInstanceOf(BusinessException.class);
            }
        }
        assertThat(succeeded).isEqualTo(1);
        assertThat(callCount()).isEqualTo(10);
    }

    @Test
    void 어제_KST_호출은_세지_않는다() {
        insertCalls(15, "READY", today().minusSeconds(1));

        assertThat(aiCallService.reserveReason(ID, null).remainingToday()).isEqualTo(14);
    }

    @Test
    void 성공하면_결과와_해시를_저장한다() {
        ReasonCallSlot slot = aiCallService.reserveReason(ID, new byte[32]);

        aiCallService.succeed(slot.callId(), "{\"ok\": true}");

        assertThat(jdbc.queryForObject(
                        "select concat(status, ':', json_extract(result, '$.ok'), ':', length(input_hash)) from ai_call where id = ?",
                        String.class,
                        slot.callId()))
                .isEqualTo("READY:true:32");
    }

    private static Instant today() {
        return LocalDate.now(KST).atStartOfDay(KST).toInstant();
    }

    private void insertCalls(int count, String status, Instant requestedAt) {
        for (int i = 0; i < count; i++) {
            jdbc.update(
                    "insert into ai_call (member_id, status, requested_at) values (?, ?, ?)",
                    ID,
                    status,
                    LocalDateTime.ofInstant(requestedAt, ZoneOffset.UTC));
        }
    }

    private int callCount() {
        return jdbc.queryForObject("select count(*) from ai_call where member_id = ?", Integer.class, ID);
    }
}
