package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.TextCheckAiCalls;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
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

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TextCheckAiCallsTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final long ID = AiMemberFixture.ID;

    @Autowired
    private TextCheckAiCalls textCheckAiCalls;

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

    @Test
    void 하루_열_번까지_예약하고_넘으면_비어_있다() {
        for (int i = 0; i < 10; i++) {
            assertThat(textCheckAiCalls.reserve(ID)).isPresent();
        }

        assertThat(textCheckAiCalls.reserve(ID)).isEmpty();
        assertThat(callCount("TEXT_CHECK")).isEqualTo(10);
    }

    @Test
    void 실패한_검사도_하루_상한에_센다() {
        insertCalls(9, "TEXT_CHECK", "READY", today());
        insertCalls(1, "TEXT_CHECK", "FAILED", today());

        assertThat(textCheckAiCalls.reserve(ID)).isEmpty();
    }

    @Test
    void 이유_생성_기록은_검사_상한에_세지_않는다() {
        insertCalls(15, "REASON", "READY", today());

        assertThat(textCheckAiCalls.reserve(ID)).isPresent();
    }

    @Test
    void 어제_KST_기록은_세지_않는다() {
        insertCalls(10, "TEXT_CHECK", "READY", today().minusSeconds(1));

        assertThat(textCheckAiCalls.reserve(ID)).isPresent();
    }

    @Test
    void 성공과_실패를_기록한다() {
        long success = textCheckAiCalls.reserve(ID).getAsLong();
        long failure = textCheckAiCalls.reserve(ID).getAsLong();

        textCheckAiCalls.succeed(success);
        textCheckAiCalls.fail(failure);

        assertThat(status(success)).isEqualTo("READY");
        assertThat(status(failure)).isEqualTo("FAILED");
    }

    /** 동시성 : 잠금을 첫 조회로 두어 9건에서 동시에 요청해도 열 건을 넘지 않는다. */
    @Test
    void 동시에_예약해도_하루_열_번을_넘지_않는다() throws Exception {
        insertCalls(9, "TEXT_CHECK", "READY", today());

        int threads = 8;
        var start = new CountDownLatch(1);
        List<Future<OptionalLong>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return textCheckAiCalls.reserve(ID);
                }));
            }
            start.countDown();
        }

        long reserved = 0;
        for (Future<OptionalLong> future : futures) {
            if (future.get().isPresent()) {
                reserved++;
            }
        }
        assertThat(reserved).isEqualTo(1);
        assertThat(callCount("TEXT_CHECK")).isEqualTo(10);
    }

    private static Instant today() {
        return LocalDate.now(KST).atStartOfDay(KST).toInstant();
    }

    private void insertCalls(int count, String type, String status, Instant requestedAt) {
        for (int i = 0; i < count; i++) {
            jdbc.update(
                    "insert into ai_call (member_id, type, status, requested_at) values (?, ?, ?, ?)",
                    ID,
                    type,
                    status,
                    LocalDateTime.ofInstant(requestedAt, ZoneOffset.UTC));
        }
    }

    private int callCount(String type) {
        return jdbc.queryForObject(
                "select count(*) from ai_call where member_id = ? and type = ?", Integer.class, ID, type);
    }

    private String status(long callId) {
        return jdbc.queryForObject("select status from ai_call where id = ?", String.class, callId);
    }
}
