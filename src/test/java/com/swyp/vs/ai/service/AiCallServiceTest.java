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
    private static final long ID = 9001L;

    @Autowired
    private AiCallService aiCallService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void createMember() {
        jdbc.update("insert into image_asset (id, object_key, content_type, size_bytes) values (?, 'a', 'b', 1)", ID);
        jdbc.update(
                "insert into level (id, level_number, name, short_name, min_points, image_id) values (?, 7, 'a', 'a', 9001, ?)",
                ID,
                ID);
        jdbc.update("insert into device (id, visitor_cookie_digest) values (?, unhex(sha2('ai', 256)))", ID);
        jdbc.update(
                "insert into member (id, kakao_subject, nickname, device_id, level_id, image_id) values (?, 'ai', 'ai', ?, ?, ?)",
                ID,
                ID,
                ID,
                ID);
    }

    @AfterEach
    void deleteMember() {
        // ai_call은 회원 삭제를 따라 지워진다.
        jdbc.update("delete from member where id = ?", ID);
        jdbc.update("delete from device where id = ?", ID);
        jdbc.update("delete from level where id = ?", ID);
        jdbc.update("delete from image_asset where id = ?", ID);
    }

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
