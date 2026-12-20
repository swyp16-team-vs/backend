package com.swyp.vs.activity;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** V19의 백필은 롤링 배포 중 옛 서버가 받은 투표를 채우려고 다시 실행할 수 있어야 한다. */
@SpringBootTest(properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
@Import(TestcontainersConfiguration.class)
@Transactional
class LaunchMetricsBackfillTest {

    @Autowired
    JdbcTemplate db;

    private long pollId;
    private long sharerDevice;
    private long voterDevice;
    private long directDevice;

    @BeforeEach
    void 사연과_기기를_준비한다() {
        DatabaseCleaner.clean(db);
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                VALUES ('backfill', '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', UTC_TIMESTAMP() + INTERVAL 1 DAY)
                """);
        pollId = db.queryForObject("SELECT id FROM poll WHERE slug = 'backfill'", Long.class);
        sharerDevice = device("sharer");
        voterDevice = device("voter");
        directDevice = device("direct");
        db.update(
                "INSERT INTO share_link (poll_id, sharer_device_id, token) VALUES (?, ?, 'backfill-token')",
                pollId,
                sharerDevice);
    }

    @Test
    void 기존_투표와_패스를_이벤트로_채우고_다시_실행해도_늘지_않는다() throws IOException {
        long shareLinkId = db.queryForObject("SELECT id FROM share_link WHERE token = 'backfill-token'", Long.class);
        long viaLink = vote(voterDevice, shareLinkId, "SWIPE");
        long sharerSelf = vote(sharerDevice, shareLinkId, "BUTTON");
        long direct = vote(directDevice, null, "BUTTON");
        db.update("INSERT INTO poll_pass (device_id, poll_id) VALUES (?, ?)", directDevice, pollId);

        runBackfill();
        runBackfill();

        Map<Long, Map<String, Object>> casts = db.queryForList("""
                        SELECT vote_id, input_mode, share_inflow, category
                        FROM server_event WHERE event_type = 'VOTE_CAST'
                        """).stream()
                .collect(java.util.stream.Collectors.toMap(
                        row -> ((Number) row.get("vote_id")).longValue(), row -> row));
        assertThat(casts).hasSize(3);
        assertThat(casts.get(viaLink)).containsEntry("input_mode", "SWIPE").containsEntry("share_inflow", true);
        assertThat(casts.get(sharerSelf)).containsEntry("share_inflow", false);
        assertThat(casts.get(direct)).containsEntry("share_inflow", false).containsEntry("category", "DAILY");
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM server_event WHERE event_type = 'PASS' AND device_id = ? AND poll_id = ?",
                        Long.class,
                        directDevice,
                        pollId))
                .isEqualTo(1);
    }

    /** 마이그레이션 파일의 백필 INSERT만 다시 실행한다. 컬럼 추가는 이미 적용돼 있다. */
    private void runBackfill() throws IOException {
        String sql = new ClassPathResource("db/migration/V19__add_launch_metrics.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        List<String> inserts = Arrays.stream(sql.split(";"))
                .map(statement -> statement
                        .lines()
                        .filter(line -> !line.strip().startsWith("--"))
                        .reduce("", (a, b) -> a + "\n" + b)
                        .strip())
                .filter(statement -> statement.startsWith("INSERT"))
                .toList();
        assertThat(inserts).hasSize(2);
        inserts.forEach(db::update);
    }

    private long device(String key) {
        db.update("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", key);
        return db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
    }

    private long vote(long deviceId, Long shareLinkId, String inputMode) {
        db.update(
                "INSERT INTO vote (device_id, poll_id, share_link_id, decision_value, input_mode) VALUES (?, ?, ?, 10, ?)",
                deviceId,
                pollId,
                shareLinkId,
                inputMode);
        return db.queryForObject(
                "SELECT id FROM vote WHERE device_id = ? AND poll_id = ?", Long.class, deviceId, pollId);
    }
}
