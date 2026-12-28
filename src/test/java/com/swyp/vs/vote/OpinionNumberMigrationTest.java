package com.swyp.vs.vote;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

class OpinionNumberMigrationTest {
    private static final String MIGRATIONS = "filesystem:src/main/resources/db/migration";

    @Test
    void 기존_의견을_유지하고_신구_버전이_같은_DB에_쓸_수_있다() throws Exception {
        try (var mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"))) {
            mysql.start();
            migrate(mysql, "21");
            try (var c = open(mysql);
                    var sql = c.createStatement()) {
                sql.executeUpdate("""
                    INSERT INTO poll (id,slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                    VALUES (1,'one','one','DAILY','BINARY','a','b','','PUBLIC',NOW()+INTERVAL 1 DAY),
                           (2,'two','two','DAILY','BINARY','a','b','','PUBLIC',NOW()+INTERVAL 1 DAY)
                    """);
                for (int i = 1; i <= 4; i++) {
                    sql.executeUpdate("INSERT INTO device (id, visitor_cookie_digest) VALUES (" + i + ",UNHEX(SHA2('"
                            + i + "',256)))");
                    sql.executeUpdate(
                            "INSERT INTO vote (id,device_id,poll_id,read_full,decision_value,input_mode) VALUES (" + i
                                    + "," + i + "," + (i == 3 ? 2 : 1) + ",false,10,'BUTTON')");
                }
                insertLegacy(c, 1, "HIDDEN");
            }
            migrate(mysql, "22");
            try (var c = open(mysql)) {
                insertLegacy(c, 2, "PUBLIC");
                insertLegacy(c, 3, "PUBLIC");
            }
            try (var c = open(mysql);
                    var sql = c.createStatement()) {
                try (var rs = sql.executeQuery(
                        "SELECT count(*) FROM other_opinion WHERE poll_id IS NULL AND juror_number IS NULL")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isEqualTo(3);
                }
                try (var rs = sql.executeQuery("SELECT MAX(last_juror_number) FROM poll")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }
                sql.executeUpdate(
                        "INSERT INTO other_opinion(vote_id,public_id,poll_id,juror_number,body) VALUES(4,LPAD('4',22,'0'),1,1,'new')");
                assertThatThrownBy(() ->
                                sql.executeUpdate("UPDATE other_opinion SET poll_id=1,juror_number=1 WHERE vote_id=2"))
                        .isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.executeUpdate("UPDATE other_opinion SET poll_id=2 WHERE vote_id=4"))
                        .isInstanceOf(SQLException.class);
                sql.executeUpdate("UPDATE other_opinion SET poll_id=2,juror_number=1 WHERE vote_id=3");
                sql.executeUpdate("DELETE FROM vote WHERE id IN (1,4)");
                try (var rs = sql.executeQuery("SELECT count(*) FROM other_opinion WHERE vote_id IN (1,4)")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }
            }
        }
    }

    private static void migrate(MySQLContainer mysql, String version) {
        Flyway.configure()
                .dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .locations(MIGRATIONS)
                .target(version)
                .load()
                .migrate();
    }

    private static Connection open(MySQLContainer mysql) throws SQLException {
        return DriverManager.getConnection(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
    }

    private static void insertLegacy(Connection c, int id, String visibility) throws SQLException {
        try (var ps = c.prepareStatement(
                "INSERT INTO other_opinion(vote_id,public_id,body,visibility,created_at) VALUES (?, LPAD(?,22,'0'),'body',?,'2026-01-01')")) {
            ps.setInt(1, id);
            ps.setString(2, String.valueOf(id));
            ps.setString(3, visibility);
            ps.executeUpdate();
        }
    }
}
