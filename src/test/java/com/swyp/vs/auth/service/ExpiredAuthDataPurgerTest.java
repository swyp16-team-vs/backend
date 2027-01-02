package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestMemberRegistration;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ExpiredAuthDataPurgerTest {

    private static final Duration EXPIRED = Duration.ofHours(-2);
    private static final Duration JUST_EXPIRED = Duration.ofMinutes(-10);
    private static final Duration ACTIVE = Duration.ofMinutes(10);

    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberQuery members;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ExpiredAuthDataPurger purger;

    private final Instant now = Instant.now();

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(db);
    }

    @AfterEach
    void tearDown() {
        DatabaseCleaner.clean(db);
    }

    @Test
    void 만료된_로그인_시도만_지우고_가입_대기_중인_시도는_남긴다() {
        insertAttempt("expired", EXPIRED, null);
        insertAttempt("signup-expired", EXPIRED, EXPIRED);
        insertAttempt("signup-waiting", EXPIRED, ACTIVE);
        insertAttempt("just-expired", JUST_EXPIRED, null);
        insertAttempt("active", ACTIVE, null);

        purger.purge();

        assertThat(db.queryForList("SELECT state_hash FROM oauth_login_attempts", String.class))
                .containsExactlyInAnyOrder("signup-waiting", "just-expired", "active");
    }

    @Test
    void 만료된_토큰만_지우고_재사용_탐지에_쓰는_만료_전_회전_토큰은_남긴다() {
        db.update("INSERT INTO device(id, visitor_cookie_digest) VALUES (1, UNHEX(SHA2('purge', 256)))");
        long memberId = TestMemberRegistration.register(members, tx, "purge", 1L, now, true)
                .id();
        insertToken(memberId, "expired", EXPIRED, false);
        insertToken(memberId, "expired-rotated", EXPIRED, true);
        insertToken(memberId, "rotated", ACTIVE, true);
        insertToken(memberId, "active", ACTIVE, false);

        purger.purge();

        assertThat(db.queryForObject("SELECT COUNT(*) FROM refresh_token", Integer.class))
                .isEqualTo(2);
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM refresh_token WHERE expires_at > ?", Integer.class, utc(Duration.ZERO)))
                .isEqualTo(2);
    }

    @Test
    void 한_번에_지우는_개수를_넘어도_모두_지운다() {
        for (int i = 0; i <= ExpiredAuthDataPurger.BATCH_SIZE; i++) {
            insertAttempt("expired-" + i, EXPIRED, null);
        }

        purger.purge();

        assertThat(db.queryForObject("SELECT COUNT(*) FROM oauth_login_attempts", Integer.class))
                .isZero();
    }

    private void insertAttempt(String stateHash, Duration expiresIn, Duration signupExpiresIn) {
        db.update("""
                INSERT INTO oauth_login_attempts(state_hash, visitor_cookie_digest, return_to, expires_at, signup_expires_at)
                VALUES (?, UNHEX(SHA2('visitor', 256)), '/', ?, ?)
                """, stateHash, utc(expiresIn), signupExpiresIn == null ? null : utc(signupExpiresIn));
    }

    private void insertToken(long memberId, String token, Duration expiresIn, boolean rotated) {
        db.update("""
                INSERT INTO refresh_token(member_id, device_id, token_digest, expires_at, rotated_at)
                VALUES (?, 1, UNHEX(SHA2(?, 256)), ?, ?)
                """, memberId, token, utc(expiresIn), rotated ? utc(EXPIRED) : null);
    }

    private LocalDateTime utc(Duration offset) {
        return LocalDateTime.ofInstant(now.plus(offset), ZoneOffset.UTC);
    }
}
