package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.swyp.vs.VsApplication;
import com.swyp.vs.member.MemberQuery;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.TaskScheduler;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

class WithdrawalRestartRecoveryTest {

    /**
     * 탈퇴 접수 직후 앱이 종료돼도,
     * 재기동한 앱의 스케줄러가 DB에 남은 같은 탈퇴 건을 찾아
     * 사용자 재요청 없이 회원 삭제까지 완료하는지 확인하는 테스트
     */
    @Test
    void 앱을_재기동하면_스케줄러가_기존_미완료_탈퇴를_자동으로_완료한다() throws InterruptedException {
        try (var mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"))) {
            mysql.start();

            // 앱의 커넥션 풀과 독립적이므로 두 앱이 모두 내려간 동안에도 조회할 수 있다.
            var db = new JdbcTemplate(
                    new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword()));

            long memberId;
            long guardId;

            // 1. 접수를 커밋하되 첫 번째 앱이 스스로 정리하지 못하게 한다.
            try (var first = startApp(mysql, false)) {
                memberId = registerMember(first, db);
                var withdrawals = first.getBean(WithdrawalService.class);

                // 웹훅의 DB 접수 단계만 실행한다. 즉시 정리 작업은 제출하지 않는다.
                assertThat(withdrawals.acceptKakaoUnlink("123", Instant.now())).contains(memberId);

                guardId =
                        db.queryForObject("SELECT id FROM withdrawal_guard WHERE member_id = ?", Long.class, memberId);
            }

            // 2. 첫 번째 앱이 종료된 뒤에도 접수 기록과 회원이 실제 DB에 남아 있다.
            assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard g
                    JOIN `member` m ON m.id = g.member_id
                    WHERE g.id = ?
                      AND m.id = ?
                      AND g.requested_at IS NOT NULL
                      AND g.unlinked_at IS NOT NULL
                      AND g.completed_at IS NULL
                    """, Integer.class, guardId, memberId)).isOne();

            // 3. 같은 DB로 새 앱을 시작한다. 여기서부터 테스트는 DB 조회만 한다.
            try (var second = startApp(mysql, true)) {
                long deadline = System.nanoTime() + Duration.ofMinutes(2).toNanos();

                while (!isCompleted(db, guardId, memberId) && System.nanoTime() < deadline) {
                    Thread.sleep(1000);
                }

                assertThat(isCompleted(db, guardId, memberId))
                        .as("재기동 후 기존 탈퇴 기록 %d 완료 및 회원 %d 삭제", guardId, memberId)
                        .isTrue();
            }
        }
    }

    private ConfigurableApplicationContext startApp(MySQLContainer mysql, boolean schedulingEnabled) {
        var app = new SpringApplicationBuilder(VsApplication.class);

        if (!schedulingEnabled) {
            // 첫 번째 앱에만 적용한다. 두 번째 앱은 운영 코드의 TaskScheduler를 쓴다.
            app.initializers(
                    context -> context.getBeanFactory().registerSingleton("taskScheduler", mock(TaskScheduler.class)));
        }

        return app.run(
                "--server.port=0",
                "--spring.docker.compose.enabled=false",
                "--spring.datasource.url=" + mysql.getJdbcUrl(),
                "--spring.datasource.username=" + mysql.getUsername(),
                "--spring.datasource.password=" + mysql.getPassword());
    }

    private long registerMember(ConfigurableApplicationContext app, JdbcTemplate db) {
        db.update("""
                INSERT INTO device (id, visitor_cookie_digest)
                VALUES (1, UNHEX(SHA2('withdrawal-restart-test', 256)))
                """);

        var members = app.getBean(MemberQuery.class);
        return members.registerKakaoMember(
                        "123",
                        1L,
                        Map.of(
                                MemberQuery.AgreementType.MINIMUM_AGE, "v1",
                                MemberQuery.AgreementType.TERMS, "v1",
                                MemberQuery.AgreementType.PRIVACY, "v1"),
                        Instant.now(),
                        true,
                        1)
                .id();
    }

    private boolean isCompleted(JdbcTemplate db, long guardId, long memberId) {
        return Integer.valueOf(1).equals(db.queryForObject("""
                SELECT COUNT(*)
                FROM withdrawal_guard g
                WHERE g.id = ?
                  AND g.unlinked_at IS NOT NULL
                  AND g.completed_at IS NOT NULL
                  AND g.member_id IS NULL
                  AND g.next_retry_at IS NULL
                  AND NOT EXISTS (
                      SELECT 1 FROM `member` m WHERE m.id = ?
                  )
                """, Integer.class, guardId, memberId));
    }
}
