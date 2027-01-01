package com.swyp.vs.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.report.repository.ReportRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 다른 테스트의 기록을 지우지 않도록 과거 시각을 현재로 두고 실행한다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReportPurgeJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2020, 3, 31, 0, 0);
    private static final LocalDateTime YEAR_AGO = NOW.minusYears(1);
    private static final long DEVICE = 9101L;
    /** 신고와 검토는 대상에 FK가 없어 실제 사연 없이 넣는다. */
    private static final long TARGET = 910_100L;

    @Autowired
    private ReportRepository reports;

    @Autowired
    private ModerationQuery moderation;

    @Autowired
    private ReportPurgeProperties configured;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update(
                "INSERT INTO device (id, visitor_cookie_digest) VALUES (?, UNHEX(SHA2('report-purge', 256)))", DEVICE);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM report WHERE device_id = ?", DEVICE);
        jdbc.update("DELETE FROM review WHERE target_id BETWEEN ? AND ?", TARGET, TARGET + 9);
        jdbc.update("DELETE FROM device WHERE id = ?", DEVICE);
    }

    @Test
    void 신고는_접수한_지_1년이_된_기록부터_지운다() {
        insertReport(TARGET, YEAR_AGO);
        insertReport(TARGET + 1, YEAR_AGO.plusNanos(1_000));

        purge(configured);

        assertThat(reportTargets()).containsExactly(TARGET + 1);
    }

    @Test
    void 제재는_결정한_지_1년이_된_기록부터_지우고_결정_전_검토는_남긴다() {
        insertReview(TARGET, YEAR_AGO.minusDays(1), YEAR_AGO);
        insertReview(TARGET + 1, YEAR_AGO.minusDays(1), YEAR_AGO.plusNanos(1_000));
        insertReview(TARGET + 2, YEAR_AGO.minusDays(1), null);

        purge(configured);

        assertThat(reviewTargets()).containsExactly(TARGET + 1, TARGET + 2);
    }

    @Test
    void 한_번에_지우는_건수보다_많아도_모두_지운다() {
        for (int i = 0; i < 5; i++) {
            insertReport(TARGET + i, YEAR_AGO.minusDays(i + 1));
            insertReview(TARGET + i, YEAR_AGO.minusDays(i + 1), YEAR_AGO);
        }

        purge(new ReportPurgeProperties(configured.retention(), 2));

        assertThat(reportTargets()).isEmpty();
        assertThat(reviewTargets()).isEmpty();
    }

    @Test
    void 보관_기간은_0보다_커야_한다() {
        assertThatThrownBy(() -> new ReportPurgeProperties(Period.ZERO, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void purge(ReportPurgeProperties properties) {
        new ReportPurgeJob(reports, moderation, properties, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC))
                .purgeExpired();
    }

    private void insertReport(long targetId, LocalDateTime createdAt) {
        jdbc.update(
                "INSERT INTO report (device_id, target_type, target_id, reason, created_at)"
                        + " VALUES (?, 'POLL', ?, 'HATE_SPEECH', ?)",
                DEVICE,
                targetId,
                createdAt);
    }

    private void insertReview(long targetId, LocalDateTime createdAt, LocalDateTime decidedAt) {
        jdbc.update(
                "INSERT INTO review (target_type, target_id, decision, created_at, decided_at)"
                        + " VALUES ('POLL', ?, ?, ?, ?)",
                targetId,
                decidedAt == null ? null : "RESTORE",
                createdAt,
                decidedAt);
    }

    private List<Long> reportTargets() {
        return jdbc.queryForList(
                "SELECT target_id FROM report WHERE device_id = ? ORDER BY target_id", Long.class, DEVICE);
    }

    private List<Long> reviewTargets() {
        return jdbc.queryForList(
                "SELECT target_id FROM review WHERE target_id BETWEEN ? AND ? ORDER BY target_id",
                Long.class,
                TARGET,
                TARGET + 9);
    }
}
