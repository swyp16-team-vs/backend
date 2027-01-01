package com.swyp.vs.vote;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/** V24는 이전 버전 서버가 투표를 받는 동안 실행된다. */
class OpinionNumberBackfillTest {

    private static final String MIGRATIONS = "filesystem:src/main/resources/db/migration";

    private MySQLContainer mysql;
    private Connection db;

    @BeforeEach
    void V23까지_적용하고_사연을_준비한다() throws SQLException {
        mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"));
        mysql.start();
        migrate("23");
        db = open();
        for (int poll = 1; poll <= 3; poll++) {
            execute(db, """
                    INSERT INTO poll (id,slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                    VALUES (%1$d,'poll-%1$d','제목','DAILY','BINARY','a','b','','PUBLIC',NOW()+INTERVAL 1 DAY)
                    """.formatted(poll));
        }
    }

    @AfterEach
    void 정리한다() throws SQLException {
        if (db != null) {
            db.close();
        }
        mysql.stop();
    }

    @Test
    void 발급된_번호는_그대로_두고_기존_의견을_작성_순서대로_뒤에_잇는다() throws SQLException {
        legacyOpinion(db, 1, 1, "PUBLIC", "2026-01-03");
        legacyOpinion(db, 2, 1, "HIDDEN", "2026-01-01");
        legacyOpinion(db, 3, 1, "PUBLIC", "2026-01-01");
        numberedOpinion(db, 4, 1, 1);
        numberedOpinion(db, 5, 1, 2);
        // 2번 의견이 지워져 마지막 번호가 남은 의견 수보다 큰 사연
        execute(db, "UPDATE poll SET last_juror_number = 5 WHERE id = 1");
        legacyOpinion(db, 6, 2, "PUBLIC", "2026-01-01");
        numberedOpinion(db, 7, 3, 1);

        migrate("24");

        assertThat(opinions()).containsExactly("1:1:8", "2:1:6", "3:1:7", "4:1:1", "5:1:2", "6:2:1", "7:3:1");
        assertThat(lastNumbers()).containsExactly("1:8", "2:1", "3:1");
    }

    @Test
    void 백필_중_들어온_투표와_번호가_겹치지_않고_교착도_없다() throws Exception {
        legacyOpinion(db, 1, 1, "PUBLIC", "2026-01-01");
        legacyOpinion(db, 2, 1, "PUBLIC", "2026-01-02");
        legacyOpinion(db, 3, 2, "PUBLIC", "2026-01-01");

        try (var vote = open()) {
            vote.setAutoCommit(false);
            execute(vote, "SELECT id FROM poll WHERE id = 1 FOR UPDATE");

            var backfill = CompletableFuture.runAsync(() -> migrate("24"));
            awaitLockWait(backfill);

            numberedOpinion(vote, 4, 1, 1);
            vote.commit();
            backfill.get(20, TimeUnit.SECONDS);
        }

        assertThat(opinions()).containsExactly("1:1:2", "2:1:3", "3:2:1", "4:1:1");
        assertThat(lastNumbers()).containsExactly("1:3", "2:1", "3:0");
    }

    private void awaitLockWait(CompletableFuture<Void> backfill) throws Exception {
        // innodb_trx는 0.1초 안에 다시 읽으면 갱신되지 않아 잠금 대기를 바로 보여주는 테이블을 쓴다. 조회 권한이 있는 root로 읽는다.
        try (var root = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword())) {
            Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
            while (rows(root, "SELECT REQUESTING_ENGINE_LOCK_ID FROM performance_schema.data_lock_waits")
                    .isEmpty()) {
                assertThat(backfill).as("백필이 사연 잠금을 기다려야 한다").isNotDone();
                assertThat(Instant.now()).isBefore(deadline);
                Thread.sleep(50);
            }
        }
    }

    private List<String> opinions() throws SQLException {
        return rows(db, "SELECT CONCAT_WS(':', vote_id, poll_id, juror_number) FROM other_opinion ORDER BY vote_id");
    }

    private List<String> lastNumbers() throws SQLException {
        return rows(db, "SELECT CONCAT_WS(':', id, last_juror_number) FROM poll ORDER BY id");
    }

    private static void legacyOpinion(Connection c, int id, int pollId, String visibility, String createdAt)
            throws SQLException {
        vote(c, id, pollId);
        execute(
                c,
                "INSERT INTO other_opinion (vote_id,public_id,body,visibility,created_at) VALUES (%1$d,LPAD('%1$d',22,'0'),'본문','%2$s','%3$s')"
                        .formatted(id, visibility, createdAt));
    }

    private static void numberedOpinion(Connection c, int id, int pollId, int number) throws SQLException {
        vote(c, id, pollId);
        execute(
                c,
                "INSERT INTO other_opinion (vote_id,public_id,poll_id,juror_number,body) VALUES (%1$d,LPAD('%1$d',22,'0'),%2$d,%3$d,'본문')"
                        .formatted(id, pollId, number));
        execute(c, "UPDATE poll SET last_juror_number = %d WHERE id = %d".formatted(number, pollId));
    }

    private static void vote(Connection c, int id, int pollId) throws SQLException {
        execute(c, "INSERT INTO device (id,visitor_cookie_digest) VALUES (%1$d,UNHEX(SHA2('%1$d',256)))".formatted(id));
        execute(
                c,
                "INSERT INTO vote (id,device_id,poll_id,read_full,decision_value,input_mode) VALUES (%1$d,%1$d,%2$d,false,10,'BUTTON')"
                        .formatted(id, pollId));
    }

    private static void execute(Connection c, String sql) throws SQLException {
        try (var statement = c.createStatement()) {
            statement.execute(sql);
        }
    }

    private static List<String> rows(Connection c, String sql) throws SQLException {
        try (var statement = c.createStatement();
                var rs = statement.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(rs.getString(1));
            }
            return rows;
        }
    }

    private void migrate(String version) {
        Flyway.configure()
                .dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .locations(MIGRATIONS)
                .target(version)
                .load()
                .migrate();
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
    }
}
