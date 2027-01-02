package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.config.AiCallPurgeProperties;
import com.swyp.vs.ai.repository.AiCallRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneOffset;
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
class AiCallPurgeJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2020, 3, 31, 0, 0);

    @Autowired
    private AiCallRepository calls;

    @Autowired
    private AiCallPurgeProperties configured;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
    }

    @AfterEach
    void tearDown() {
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 요청한_지_30일이_된_기록부터_지운다() {
        insertCall(NOW.minusDays(30));
        insertCall(NOW.minusDays(30).plusNanos(1_000));

        purge(configured);

        assertThat(jdbc.queryForList(
                        "select requested_at from ai_call where member_id = ?",
                        LocalDateTime.class,
                        AiMemberFixture.ID))
                .containsExactly(NOW.minusDays(30).plusNanos(1_000));
    }

    @Test
    void 한_번에_지우는_건수보다_많아도_모두_지운다() {
        for (int i = 0; i < 5; i++) {
            insertCall(NOW.minusDays(31 + i));
        }

        purge(new AiCallPurgeProperties(configured.retention(), 2));

        assertThat(jdbc.queryForObject(
                        "select count(*) from ai_call where member_id = ?", Long.class, AiMemberFixture.ID))
                .isZero();
    }

    @Test
    void 보관_기간은_0보다_커야_한다() {
        assertThatThrownBy(() -> new AiCallPurgeProperties(Period.ZERO, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void purge(AiCallPurgeProperties properties) {
        new AiCallPurgeJob(calls, properties, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC))
                .purgeExpired();
    }

    private void insertCall(LocalDateTime requestedAt) {
        jdbc.update(
                "insert into ai_call (member_id, status, requested_at) values (?, 'READY', ?)",
                AiMemberFixture.ID,
                requestedAt);
    }
}
