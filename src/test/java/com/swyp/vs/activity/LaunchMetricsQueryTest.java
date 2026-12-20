package com.swyp.vs.activity;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** docs/metrics/launch-metrics.sql을 그대로 실행해 기간 경계와 테스트 기기 제외를 확인한다. */
@SpringBootTest(properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
@Import(TestcontainersConfiguration.class)
@Transactional
class LaunchMetricsQueryTest {

    @Autowired
    JdbcTemplate db;

    private long realAuthor;
    private long realVoter;
    private long testDevice;
    private int keys;

    @BeforeEach
    void 빈_DB에서_시작한다() {
        DatabaseCleaner.clean(db);
        realAuthor = device("author", false);
        realVoter = device("voter", false);
        testDevice = device("tester", true);
    }

    @Test
    void 기간_안의_실사용자_행동만_집계하고_테스트_기기와_테스트_사연은_뺀다() throws IOException {
        // 기간은 KST 2026-12-14 00:00 ~ 12-21 00:00 = UTC 12-13 15:00 ~ 12-20 15:00
        long poll = poll("real", realAuthor, "2026-12-15 03:00:00");
        long testPoll = poll("test", testDevice, "2026-12-15 03:00:00");
        long oldPoll = poll("old", realAuthor, "2026-12-13 14:59:59");

        voteCast(realVoter, poll, true, "2026-12-13 15:00:00"); // 시작 경계는 포함
        voteCast(realVoter, oldPoll, false, "2026-12-15 03:00:00");
        voteCast(realVoter, poll, false, "2026-12-20 15:00:00"); // 끝 경계는 제외
        voteCast(testDevice, poll, false, "2026-12-15 03:00:00"); // 테스트 기기
        voteCast(realVoter, testPoll, false, "2026-12-15 03:00:00"); // 테스트 사연
        pass(realVoter, poll, "2026-12-15 03:00:00");
        pass(testDevice, poll, "2026-12-15 03:00:00");

        Map<String, Object> metrics = run();

        assertThat(metrics.get("weekly_votes")).isEqualTo(2L);
        assertThat(metrics.get("weekly_polls")).isEqualTo(1L);
        // 기간 안 실사용자 사연은 하나이고, 지금까지 실사용자 투표는 경계 밖 것을 포함해 2표
        assertThat((BigDecimal) metrics.get("avg_votes_per_poll")).isEqualByComparingTo("2.0");
        assertThat((BigDecimal) metrics.get("share_inflow_rate")).isEqualByComparingTo("50.0");
        assertThat(metrics.get("weekly_passes")).isEqualTo(1L);
    }

    /** 주석을 빼고 문장 순서대로 실행한다. 같은 트랜잭션이라 세션 변수가 이어진다. */
    private Map<String, Object> run() throws IOException {
        String sql = Files.readString(Path.of("docs/metrics/launch-metrics.sql"));
        Map<String, Object> metrics = new HashMap<>();
        Arrays.stream(sql.split(";"))
                .map(statement -> statement
                        .lines()
                        .filter(line -> !line.strip().startsWith("--"))
                        .reduce("", (a, b) -> a + "\n" + b)
                        .strip())
                .filter(statement -> !statement.isEmpty())
                .forEach(statement -> {
                    if (statement.startsWith("SELECT")) {
                        metrics.putAll(db.queryForMap(statement));
                    } else {
                        db.execute(statement);
                    }
                });
        return metrics;
    }

    private long device(String key, boolean test) {
        db.update("INSERT INTO device (visitor_cookie_digest, test_device) VALUES (UNHEX(SHA2(?, 256)), ?)", key, test);
        return db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
    }

    private long poll(String slug, long deviceId, String createdAtUtc) {
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', UTC_TIMESTAMP() + INTERVAL 1 DAY)
                """, slug);
        long pollId = db.queryForObject("SELECT id FROM poll WHERE slug = ?", Long.class, slug);
        event("POLL_CREATED", deviceId, pollId, null, createdAtUtc);
        return pollId;
    }

    private void voteCast(long deviceId, long pollId, boolean shareInflow, String atUtc) {
        event("VOTE_CAST", deviceId, pollId, shareInflow, atUtc);
    }

    private void pass(long deviceId, long pollId, String atUtc) {
        event("PASS", deviceId, pollId, null, atUtc);
    }

    private void event(String type, long deviceId, long pollId, Boolean shareInflow, String atUtc) {
        db.update("""
                INSERT INTO server_event (device_id, poll_id, event_type, idempotency_key, share_inflow, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, deviceId, pollId, type, "metrics-test:" + keys++, shareInflow, atUtc);
    }
}
