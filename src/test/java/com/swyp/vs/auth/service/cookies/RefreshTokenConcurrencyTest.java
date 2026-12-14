package com.swyp.vs.auth.service.cookies;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@DirtiesContext(
    classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RefreshTokenConcurrencyTest {

    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberQuery members;

    @Autowired
    RefreshTokenService tokens;

    @Autowired
    TransactionTemplate tx;

    private long memberId;

    @BeforeEach
    void setUp() {

        db.update("""
                INSERT INTO device (
                    id,
                    visitor_cookie_digest
                )
                VALUES
                    (1, UNHEX(SHA2('refresh-device-1', 256))),
                    (2, UNHEX(SHA2('refresh-device-2', 256)))
                """);

        memberId = members.registerKakaoMember(
            "123",
            1L,
            Map.of(
                MemberQuery.AgreementType.MINIMUM_AGE, "v1",
                MemberQuery.AgreementType.TERMS, "v1",
                MemberQuery.AgreementType.PRIVACY, "v1"),
            Instant.now(),
            true
        ).id();
    }

    /**
     * 테스트용 Refresh Token을 발급한다.
     */
    private String issueToken(long deviceId) {

        return tx.execute(status ->
            tokens.issueInitial(
                memberId,
                deviceId,
                Instant.now()));
    }

    /**
     * 해당 회원의 활성 Refresh Token 개수를 조회한다.
     */
    private int activeTokenCount() {

        return db.queryForObject("""
                SELECT COUNT(*)
                FROM refresh_token
                WHERE member_id = ?
                  AND revoked_at IS NULL
                  AND expires_at > UTC_TIMESTAMP(6)
                """, Integer.class, memberId);
    }

    @Test
    void 정상적으로_재발급하면_기존_토큰을_회전하고_신규_토큰을_발급한다() {

        // given
        String rawToken = issueToken(1L);

        // when
        var result = tokens.rotate(rawToken);

        // then
        assertThat(result)
            .isInstanceOf(RefreshTokenService.Rotation.class);

        var rotation = (RefreshTokenService.Rotation) result;

        assertThat(rotation.accessToken()).isNotBlank();

        assertThat(rotation.refreshToken())
            .isNotBlank()
            .isNotEqualTo(rawToken);

        assertThat(activeTokenCount()).isOne();

        // 기존 토큰의 회전 이력 확인
        assertThat(db.queryForObject("""
                SELECT COUNT(*)
                FROM refresh_token
                WHERE member_id = ?
                  AND rotated_at IS NOT NULL
                  AND revoked_at IS NOT NULL
                """, Integer.class, memberId))
            .isOne();
    }

    @Test
    void 회전한_토큰을_재사용하면_전체_Refresh_Token을_폐기한다() {

        // given
        String firstToken = issueToken(1L);
        String otherDeviceToken = issueToken(2L);

        var firstResult = tokens.rotate(firstToken);

        assertThat(firstResult)
            .isInstanceOf(RefreshTokenService.Rotation.class);

        assertThat(activeTokenCount()).isEqualTo(2);

        // when
        var reused = tokens.rotate(firstToken);

        // then
        assertThat(reused)
            .isEqualTo(RefreshTokenService.RotationFailure.REUSED);

        assertThat(activeTokenCount()).isZero();

        // 다른 기기의 Refresh Token도 폐기되어야 한다.
        assertThat(tokens.rotate(otherDeviceToken))
            .isEqualTo(RefreshTokenService.RotationFailure.INVALID);
    }

    @Test
    void 동일한_Refresh_Token을_동시에_재발급하면_한_건만_회전에_성공한다()
        throws Exception {

        // given
        String rawToken = issueToken(1L);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor =
                 Executors.newVirtualThreadPerTaskExecutor()) {

            var first = executor.submit(() -> {

                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("동시 실행 대기 실패");
                }

                return tokens.rotate(rawToken);
            });

            var second = executor.submit(() -> {

                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("동시 실행 대기 실패");
                }

                return tokens.rotate(rawToken);
            });

            // 두 요청이 모두 준비될 때까지 대기
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();

            // when
            start.countDown();

            var results = List.of(
                first.get(10, TimeUnit.SECONDS),
                second.get(10, TimeUnit.SECONDS));

            // then
            long successCount = results.stream()
                .filter(RefreshTokenService.Rotation.class::isInstance)
                .count();

            long reusedCount = results.stream()
                .filter(result ->
                    result == RefreshTokenService.RotationFailure.REUSED)
                .count();

            // 동일한 Refresh Token으로 한 번만 발급된다.
            assertThat(successCount).isEqualTo(1L);

            // 나머지 한 요청은 재사용으로 감지된다.
            assertThat(reusedCount).isEqualTo(1L);

            // 재사용 탐지 정책에 따라 전체 토큰이 폐기된다.
            assertThat(activeTokenCount()).isZero();

            // 최초 토큰과 신규 토큰만 존재해야 한다.
            assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM refresh_token
                    WHERE member_id = ?
                    """, Integer.class, memberId))
                .isEqualTo(2);
        }
    }

    @Test
    void 서로_다른_기기의_Refresh_Token은_각각_재발급할_수_있다()
        throws Exception {

        // given
        String firstToken = issueToken(1L);
        String secondToken = issueToken(2L);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor =
                 Executors.newVirtualThreadPerTaskExecutor()) {

            var first = executor.submit(() -> {

                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("동시 실행 대기 실패");
                }

                return tokens.rotate(firstToken);
            });

            var second = executor.submit(() -> {

                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("동시 실행 대기 실패");
                }

                return tokens.rotate(secondToken);
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();

            // when
            start.countDown();

            var firstResult = first.get(10, TimeUnit.SECONDS);
            var secondResult = second.get(10, TimeUnit.SECONDS);

            // then
            assertThat(firstResult)
                .isInstanceOf(RefreshTokenService.Rotation.class);

            assertThat(secondResult)
                .isInstanceOf(RefreshTokenService.Rotation.class);

            // 각 기기의 활성 Refresh Token 유지
            assertThat(activeTokenCount()).isEqualTo(2);
        }
    }

    @Test
    void 로그아웃으로_폐기한_토큰은_재사용_탐지_대상이_아니다() {

        // given
        String firstToken = issueToken(1L);
        String secondToken = issueToken(2L);

        tokens.logout(firstToken, null);

        // when
        var result = tokens.rotate(firstToken);

        // then
        assertThat(result)
            .isEqualTo(RefreshTokenService.RotationFailure.INVALID);

        // 다른 기기는 로그인 상태를 유지한다.
        assertThat(activeTokenCount()).isOne();

        assertThat(tokens.rotate(secondToken))
            .isInstanceOf(RefreshTokenService.Rotation.class);
    }
}
