package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.dto.request.KakaoSignupRequest;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.service.cookies.RefreshTokenService;
import com.swyp.vs.auth.service.oauth.KakaoClient;
import com.swyp.vs.auth.service.oauth.KakaoDisconnectClient;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.repository.MemberRepository;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

// 삭제 정책에 따라 db 값들이 delete cascade, set null 이 되는지 검사
// 탈퇴 과정에서 중간 실패 시 전체 롤백이 되는가.. 등등을 검사
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "auth.kakao.withdrawal-digest-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class WithdrawalMysqlTest {

    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberRepository members;

    @Autowired
    WithdrawalService service;

    @Autowired
    MemberQuery memberQuery;

    @Autowired
    WithdrawalProcessor processor;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    RefreshTokenService tokens;

    @Autowired
    KakaoAuthService auth;

    @Autowired
    UnlinkInbox inbox;

    @MockitoBean
    KakaoClient kakaoLogin;

    @MockitoBean
    KakaoDisconnectClient kakao;

    // 고정 id와 전역 집계를 검증하므로 빈 DB에서 시작하고, 다음 클래스에 고정 id를 남기지 않는다.
    @BeforeEach
    @AfterEach
    void cleanDatabase() {
        DatabaseCleaner.clean(db);
    }

    /**
     * Flyway가 생성한 테이블과 V10의 가입 기본값을 사용한다.
     * 회원의 사연과 다른 회원의 사연에 각각 투표와 의견을 남긴다.
     */
    private long prepare() {
        db.update("""
                insert into device (id, visitor_cookie_digest)
                values (1, unhex(sha2('withdrawal-owner',256))), (2, unhex(sha2('withdrawal-other',256)))
                """);
        long id = register("123", 1L).id();
        long other = register("456", 2L).id();
        db.update("""
                insert into poll (id, author_id, slug, title, category, judge_type, option_a, option_b,
                                  body, visibility, expires_at)
                values (1, ?, 'mine', '본인 사연', 'DAILY', 'BINARY', 'A', 'B', '본문', 'PUBLIC', now()+interval 1 day),
                       (2, ?, 'other', '타인 사연', 'DAILY', 'BINARY', 'A', 'B', '본문', 'PUBLIC', now()+interval 1 day),
                       (3, ?, 'pending', '검수 사연', 'DAILY', 'BINARY', 'A', 'B', '본문', 'PENDING', now()+interval 1 day)
                """, id, other, id);
        db.update("""
                insert into vote (id, member_id, device_id, poll_id, decision_value, input_mode)
                values (1, ?, 2, 1, 10, 'BUTTON'), (2, ?, 1, 2, 0, 'BUTTON')
                """, other, id);
        db.update("""
                insert into other_opinion (vote_id, public_id, member_id, device_id, body)
                values (1, repeat('a',22), ?, 2, '타인 의견'), (2, repeat('b',22), ?, 1, '본인 의견')
                """, other, id);
        db.update("""
                insert into server_event (id,member_id,vote_id,event_type,idempotency_key)
                values (1,?,2,'VOTE_SAVED','withdrawal-test')
                """, id);
        db.update("insert into `point` (member_id,source_event_id,action_type,delta) values (?,1,'VOTE',10)", id);
        db.update("""
                insert into badge (id,name,category,hint,code,description)
                select 1,'첫 판결','시작','첫 판결','FIRST_VOTE','첫 판결 완료' from `member` where id=?
                """, id);
        db.update("insert into member_badge (member_id,badge_id) values (?,1)", id);
        return id;
    }

    /**
     * 회원가입 서비스로 기본 프로필과 약관 동의 기록까지 생성한다.
     * 같은 카카오 계정으로 다시 가입할 때 실제 탈퇴 기록으로 지급 자격을 판정한다.
     */
    private MemberQuery.Account register(String subject, long deviceId) {
        Instant now = Instant.now();
        return memberQuery.registerKakaoMember(
                subject,
                deviceId,
                Map.of(
                        MemberQuery.AgreementType.MINIMUM_AGE, "v1",
                        MemberQuery.AgreementType.TERMS, "v1",
                        MemberQuery.AgreementType.PRIVACY, "v1"),
                now,
                !service.bonusRestricted(subject, now),
                1);
    }

    /**
     * 외부 호출을 대기시키고 동일 회원의 토큰 회전과 중복 작업을 실행한다.
     * 정리 전후의 사연, 집계, 보상과 30일 보관 기한을 MySQL에서 확인한다.
     */
    @Test
    void 연결_해제_중에는_잠금을_풀고_정리_후_투표_집계를_보존한다() throws Exception {

        // given
        long id = prepare();

        String token = tx.execute(status -> tokens.issueInitial(id, 1, Instant.now()));

        service.requestWithdrawal(id);

        var entered = new CountDownLatch(1);

        var release = new CountDownLatch(1);

        // 카카오 API 호출 중 활성화된 DB 트랜잭션이 없어야 한다.
        doAnswer(invocation -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();

                    entered.countDown();

                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();

                    return null;
                })
                .when(kakao)
                .unlink("123");

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {

            var first = pool.submit(() -> processor.process(id));

            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

                // 카카오 연결 해제 전에는 사연이 숨김 상태여야 한다.
                assertThat(db.queryForObject("""
                                SELECT COUNT(*)
                                FROM poll
                                WHERE visibility = 'HIDDEN'
                                  AND deleted_at IS NULL
                                """, Integer.class)).isEqualTo(2);

                // 탈퇴 접수된 회원은 토큰 재발급이 불가능해야 한다.
                assertThat(tokens.rotate(token)).isEqualTo(RefreshTokenService.RotationFailure.INVALID);

                // 이미 처리 중인 탈퇴 작업을 중복 실행할 수 없다.
                assertThatThrownBy(() -> processor.process(id)).isInstanceOf(IllegalStateException.class);

            } finally {

                release.countDown();
            }

            first.get(10, TimeUnit.SECONDS);
        }

        // 카카오 연결 해제 API를 한 번만 호출한다.
        verify(kakao).unlink("123");

        // 회원이 실제로 삭제되어야 한다.
        assertThat(members.existsById(id)).isFalse();

        // 공개 사연과 검수 대기 사연이 모두 삭제 상태여야 한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM poll
                        WHERE visibility = 'DELETED'
                        """, Integer.class)).isEqualTo(2);

        // 다른 사람의 사연에 남긴 투표는 회원 연결만 해제한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM vote
                        WHERE id = 2
                          AND member_id IS NULL
                        """, Integer.class)).isOne();

        // 서버 이벤트 기록은 집계용으로 유지한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM server_event
                        WHERE member_id IS NULL
                        """, Integer.class)).isOne();

        // 다른 사람의 사연에 남긴 기타 의견은 삭제한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM other_opinion
                        WHERE vote_id = 2
                        """, Integer.class)).isZero();

        // 회원의 뱃지가 삭제되어야 한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM member_badge
                        """, Integer.class)).isZero();

        // 포인트 내역은 회원 연결을 해제하고 집계용으로 유지한다.
        assertThat(db.queryForObject("""
                SELECT COUNT(*)
                FROM `point`
                WHERE member_id IS NULL
                  AND source_event_id = 1
                  AND action_type = 'VOTE'
                  AND delta = 10
                """, Integer.class)).isOne();

        // UTC DATETIME 값을 JVM 기본 시간대로 변환하지 않고 UTC로 읽는다.
        var expires = db.queryForObject("""
                        SELECT expires_at
                        FROM withdrawal_guard
                        """, LocalDateTime.class).toInstant(ZoneOffset.UTC);

        // 탈퇴 완료 시각을 기준으로 약 30일 뒤에 만료되어야 한다.
        assertThat(expires)
                .isBetween(Instant.now().plusSeconds(2591900), Instant.now().plusSeconds(2592100));

        // 만료 시각 1초 전까지는 첫 보너스가 제한되어야 한다.
        assertThat(service.bonusRestricted("123", expires.minusSeconds(1))).isTrue();

        // 만료 시각에 도달하면 첫 보너스 제한이 해제되어야 한다.
        assertThat(service.bonusRestricted("123", expires)).isFalse();

        // 같은 카카오 계정으로 재가입할 수 있어야 한다.
        var rejoined = register("123", 1L);
        assertThat(rejoined.id()).isNotEqualTo(id);

        assertThat(memberQuery.isFirstBonusEligible(rejoined.id())).isFalse();

        // 탈퇴 식별값 보관 기간이 만료된 상황을 재현한다.
        db.update("""
                UPDATE withdrawal_guard
                SET expires_at =
                    UTC_TIMESTAMP() - INTERVAL 1 SECOND
                """);

        // 1번 사연만 삭제 후 30일이 지난 상태로 만든다.
        db.update("""
                UPDATE poll
                SET deleted_at =
                    UTC_TIMESTAMP() - INTERVAL 31 DAY
                WHERE id = 1
                """);

        processor.purge();

        // 기존 탈퇴 기록이 없어져도 가입 시점의 보너스 자격은 유지한다.
        assertThat(memberQuery.isFirstBonusEligible(rejoined.id())).isFalse();

        // 30일이 지난 탈퇴 식별값이 실제로 삭제되어야 한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM withdrawal_guard
                        """, Integer.class)).isZero();

        // 삭제 사연에 연결된 투표만 제거되고 타인 사연의 투표는 유지된다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM vote
                        """, Integer.class)).isOne();

        // 삭제 사연에 연결된 기타 의견도 함께 삭제한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM other_opinion
                        """, Integer.class)).isZero();

        // 삭제 후 30일이 지나지 않은 사연은 유지되어야 한다.
        assertThat(db.queryForObject("""
                        SELECT COUNT(*)
                        FROM poll
                        WHERE id = 3
                        """, Integer.class)).isOne();
    }

    /**
     * 탈퇴 접수 도중 Refresh Token 폐기에 실패하면
     * 탈퇴 기록 생성과 사연 숨김이 모두 롤백되어야 한다.
     * 기존 로그인 세션도 계속 사용할 수 있어야 한다.
     */
    @Test
    void 탈퇴_접수에_실패하면_전체_변경을_롤백한다() {

        // given
        long id = prepare();

        String token = tx.execute(status -> tokens.issueInitial(id, 1L, Instant.now()));

        // Refresh Token 폐기 시 DB 오류가 발생하도록 설정한다.
        db.execute("""
            ALTER TABLE refresh_token
            ADD CONSTRAINT ck_test_revoke_failure
            CHECK (revoked_at IS NULL)
            """);

        // when
        try {
            assertThatThrownBy(() -> service.requestWithdrawal(id)).isInstanceOf(RuntimeException.class);

        } finally {
            db.execute("""
                ALTER TABLE refresh_token
                DROP CHECK ck_test_revoke_failure
                """);
        }

        // then

        // 회원은 삭제되지 않아야 한다.
        assertThat(members.existsById(id)).isTrue();

        // 탈퇴 접수 기록은 롤백되어야 한다.
        assertThat(service.isWithdrawalRequested(id)).isFalse();

        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard
                    WHERE member_id = ?
                    """, Integer.class, id)).isZero();

        // 공개 사연의 상태가 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT visibility
                    FROM poll
                    WHERE id = 1
                    """, String.class)).isEqualTo("PUBLIC");

        // 검수 중인 사연의 상태도 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT visibility
                    FROM poll
                    WHERE id = 3
                    """, String.class)).isEqualTo("PENDING");

        // Refresh Token은 폐기되지 않아야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM refresh_token
                    WHERE member_id = ?
                      AND revoked_at IS NULL
                    """, Integer.class, id)).isOne();

        // 기존 Refresh Token으로 재발급할 수 있어야 한다.
        assertThat(tokens.rotate(token)).isInstanceOf(RefreshTokenService.Rotation.class);

        // 접수에 실패했으므로 카카오 연결 해제는 호출하지 않는다.
        verifyNoInteractions(kakao);
    }

    /** 202 반환하는 상황
     * 탈퇴 접수 후 카카오 연결 해제에 실패하면
     * 회원 데이터는 유지하고 계정 사용은 차단한다.
     * 이후 서버가 재시도할 수 있도록 탈퇴 기록을 유지한다.
     */
    @Test
    void 카카오_연결_해제에_실패하면_회원을_유지하고_인증을_차단한다() {

        // given
        long id = prepare();

        String token = tx.execute(status -> tokens.issueInitial(id, 1L, Instant.now()));

        service.requestWithdrawal(id);

        doThrow(new IllegalStateException("카카오 연결 해제 실패")).when(kakao).unlink("123");

        // when
        assertThatThrownBy(() -> processor.process(id))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("카카오 연결 해제 실패");

        // then
        verify(kakao).unlink("123");

        // 회원은 아직 삭제되지 않아야 한다.
        assertThat(members.existsById(id)).isTrue();

        // 탈퇴 접수 상태가 유지되어야 한다.
        assertThat(service.isWithdrawalRequested(id)).isTrue();

        // 기존 Refresh Token을 사용할 수 없어야 한다.
        assertThat(tokens.rotate(token)).isEqualTo(RefreshTokenService.RotationFailure.INVALID);

        // 공개 및 검수 중 사연은 숨김 상태여야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM poll
                    WHERE author_id = ?
                      AND visibility = 'HIDDEN'
                      AND deleted_at IS NULL
                    """, Integer.class, id)).isEqualTo(2);

        // 포인트 내역은 아직 회원과 연결되어 있어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM `point`
                    WHERE member_id = ?
                    """, Integer.class, id)).isOne();

        // 획득 뱃지도 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM member_badge
                    WHERE member_id = ?
                    """, Integer.class, id)).isOne();

        // 재시도 가능한 상태로 저장되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard
                    WHERE member_id = ?
                      AND requested_at IS NOT NULL
                      AND unlinked_at IS NULL
                      AND completed_at IS NULL
                      AND retry_count = 1
                      AND next_retry_at IS NOT NULL
                    """, Integer.class, id)).isOne();
    }

    /**
     * 카카오 연결 해제가 성공한 뒤 회원 삭제에 실패하면
     * 연결 해제 확인 기록은 유지하고 회원 정리 작업만 롤백한다.
     * 재시도 시 카카오 API를 다시 호출하지 않는다.
     */
    @Test
    void 회원_삭제에_실패해도_카카오_연결_해제_기록은_유지한다() {

        // given
        long id = prepare();

        service.requestWithdrawal(id);

        // 회원 삭제를 제한하는 테스트용 외래 키를 생성한다.
        db.execute("""
            CREATE TABLE withdrawal_delete_block (
                member_id BIGINT NOT NULL,
                CONSTRAINT fk_test_withdrawal_block
                    FOREIGN KEY (member_id)
                    REFERENCES `member` (id)
                    ON DELETE RESTRICT
            )
            """);

        db.update("""
            INSERT INTO withdrawal_delete_block (member_id)
            VALUES (?)
            """, id);

        // when
        try {
            assertThatThrownBy(() -> processor.process(id)).isInstanceOf(RuntimeException.class);

        } finally {
            db.execute("DROP TABLE withdrawal_delete_block");
        }

        // then

        // 카카오 연결 해제는 이미 성공했다.
        verify(kakao, times(1)).unlink("123");

        // 회원 삭제는 롤백되어야 한다.
        assertThat(members.existsById(id)).isTrue();

        // 사연 삭제도 롤백되어 숨김 상태로 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM poll
                    WHERE author_id = ?
                      AND visibility = 'HIDDEN'
                      AND deleted_at IS NULL
                    """, Integer.class, id)).isEqualTo(2);

        // 카카오 연결 해제 확인 기록은 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard
                    WHERE member_id = ?
                      AND unlinked_at IS NOT NULL
                      AND completed_at IS NULL
                      AND retry_count = 1
                      AND next_retry_at IS NOT NULL
                    """, Integer.class, id)).isOne();

        // 재시도 예정 시각을 과거로 변경한다.
        db.update("""
            UPDATE withdrawal_guard
            SET next_retry_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND
            WHERE member_id = ?
            """, id);

        // 재시도
        processor.retry();

        // 카카오 API는 최초 한 번만 호출되어야 한다.
        verify(kakao, times(1)).unlink("123");

        // 회원 삭제가 완료되어야 한다.
        assertThat(members.existsById(id)).isFalse();

        // 탈퇴 완료 기록이 남아야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard
                    WHERE member_id IS NULL
                      AND unlinked_at IS NOT NULL
                      AND completed_at IS NOT NULL
                      AND next_retry_at IS NULL
                    """, Integer.class)).isOne();
    }

    /**
     * 카카오 연결 해제 실패 후 재시도 예정 시각에 도달하면
     * 스케줄러가 미완료 탈퇴를 조회하고 회원 삭제를 완료한다.
     */
    @Test
    void 스케줄러가_재시도_대상을_조회하여_탈퇴를_완료한다() {

        // given
        long id = prepare();

        service.requestWithdrawal(id);

        // 최초 호출은 실패하고 두 번째 호출은 성공한다.
        doThrow(new IllegalStateException("카카오 연결 해제 실패"))
                .doNothing()
                .when(kakao)
                .unlink("123");

        assertThatThrownBy(() -> processor.process(id))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("카카오 연결 해제 실패");

        // 최초 처리 실패 상태 확인
        assertThat(members.existsById(id)).isTrue();

        assertThat(service.isWithdrawalRequested(id)).isTrue();

        // 재시도 예정 시각 이전에는 처리하면 안 된다.
        db.update("""
            UPDATE withdrawal_guard
            SET next_retry_at = UTC_TIMESTAMP(6) + INTERVAL 1 HOUR
            WHERE member_id = ?
            """, id);

        processor.retry();

        verify(kakao, times(1)).unlink("123");

        assertThat(members.existsById(id)).isTrue();

        // 재시도 예정 시각이 지난 상태로 변경한다.
        db.update("""
            UPDATE withdrawal_guard
            SET next_retry_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND
            WHERE member_id = ?
            """, id);

        // when
        processor.retry();

        // then

        // 최초 실패 1회, 재시도 성공 1회
        verify(kakao, times(2)).unlink("123");

        // 회원 삭제 완료
        assertThat(members.existsById(id)).isFalse();

        // 작성한 사연은 삭제 상태로 변경되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM poll
                    WHERE id IN (1, 3)
                      AND visibility = 'DELETED'
                      AND deleted_at IS NOT NULL
                    """, Integer.class)).isEqualTo(2);

        // 타인의 사연은 유지되어야 한다.
        assertThat(db.queryForObject("""
                    SELECT visibility
                    FROM poll
                    WHERE id = 2
                    """, String.class)).isEqualTo("PUBLIC");

        // 타인의 사연에 남긴 투표는 회원 연결만 해제한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM vote
                    WHERE id = 2
                      AND member_id IS NULL
                    """, Integer.class)).isOne();

        // 타인의 사연에 남긴 기타 의견은 삭제한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM other_opinion
                    WHERE vote_id = 2
                    """, Integer.class)).isZero();

        // 포인트 기록은 집계용으로 유지한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM `point`
                    WHERE member_id IS NULL
                      AND source_event_id = 1
                      AND delta = 10
                    """, Integer.class)).isOne();

        // 획득 뱃지는 삭제한다.
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM member_badge
                    WHERE member_id = ?
                    """, Integer.class, id)).isZero();

        // 탈퇴 완료 상태 확인
        assertThat(db.queryForObject("""
                    SELECT COUNT(*)
                    FROM withdrawal_guard
                    WHERE member_id IS NULL
                      AND unlinked_at IS NOT NULL
                      AND completed_at IS NOT NULL
                      AND next_retry_at IS NULL
                    """, Integer.class)).isOne();

        // 완료된 탈퇴는 다시 처리하지 않는다.
        processor.retry();

        verify(kakao, times(2)).unlink("123");
    }

    /**
     * 웹훅 연결 해제 요청을 받고, withdrawal_guard 에 커밋까지 한 이후,
     * 회원 데이터 삭제 작업에 실패한 상황
     * 스케줄러가 DB 기록만을 보고 유실된 회원 데이터를 찾아. 회원 삭제를 마친다.
     */
    @Test
    void 웹훅_접수_직후_정리가_중단되도_재처리로_탈퇴를_완료한다() {
        long memberId = prepare();

        // 접수까지만 실행하여 커밋 직후 즉시 정리 작업이 유실된 상황을 만든다.
        var acceptedMemberId = service.acceptKakaoUnlink("123", Instant.now());

        assertThat(acceptedMemberId).contains(memberId);
        assertThat(members.existsById(memberId)).isTrue();

        // 해제 확인이 커밋됐고, 회원 정리는 아직 완료되지 않았다.
        Long guardId = db.queryForObject("""
            SELECT id
            FROM withdrawal_guard
            WHERE member_id = ?
              AND requested_at IS NOT NULL
              AND unlinked_at IS NOT NULL
              AND completed_at IS NULL
            """, Long.class, memberId);
        assertThat(guardId).isNotNull();

        assertThat(db.queryForObject("""
            SELECT COUNT(*)
            FROM poll
            WHERE id IN (1, 3)
              AND visibility = 'HIDDEN'
              AND deleted_at IS NULL
            """, Integer.class)).isEqualTo(2);

        // next_retry_at을 수정하지 않는다.
        // 실제로 저장된 접수 기록을 스케줄러가 스스로 찾을 수 있어야 한다.
        processor.retry();

        assertThat(members.existsById(memberId)).isFalse();

        // 완료 시 member_id가 NULL이 되므로 접수 때 저장한 guardId로 비교한다.
        assertThat(db.queryForObject("""
            SELECT COUNT(*)
            FROM withdrawal_guard
            WHERE id = ?
              AND member_id IS NULL
              AND unlinked_at IS NOT NULL
              AND completed_at IS NOT NULL
              AND next_retry_at IS NULL
            """, Integer.class, guardId)).isOne();

        assertThat(db.queryForObject("""
            SELECT COUNT(*)
            FROM poll
            WHERE id IN (1, 3)
              AND visibility = 'DELETED'
              AND deleted_at IS NOT NULL
            """, Integer.class)).isEqualTo(2);

        // 웹훅으로 이미 해제가 확인됐으므로 복구 중에도 카카오 호출은 0회다.
        verifyNoInteractions(kakao);
    }

    /**
     * 웹훅 접수 전에 발급받은 kakao_signup 토큰으로 접수 완료 후 가입을 요청하면
     * AUTH_SIGNUP_SESSION_INVALID로 거부되고 회원과 리프레시 토큰이 생성되지 않는다.
     * 이후 같은 카카오 계정으로 다시 인증해 발급받은 토큰으로는 가입에 성공한다.
     */
    @Test
    void 웹훅_접수_전_가입토큰은_거부하고_같은_계정으로_재인증하면_가입된다() {
        String subject = "723456789";
        String visitorId = UUID.randomUUID().toString();

        when(kakaoLogin.authorizationUri(anyString())).thenAnswer(invocation -> {
            String state = invocation.getArgument(0, String.class);
            return URI.create("https://example.test/oauth?state=" + state);
        });
        when(kakaoLogin.exchangeCodeForSubject("before-unlink")).thenReturn(subject);
        when(kakaoLogin.exchangeCodeForSubject("after-unlink")).thenReturn(subject);

        var request = new KakaoSignupRequest(
                List.of(
                        new KakaoSignupRequest.Agreement("MINIMUM_AGE", "v1", true),
                        new KakaoSignupRequest.Agreement("TERMS", "v1", true),
                        new KakaoSignupRequest.Agreement("PRIVACY", "v1", true)),
                null);

        // 가입 화면에서 연결을 해제한 상황
        String oldToken = issueSignupToken(visitorId, "before-unlink");
        inbox.receive(subject);

        Long sessionsBefore = db.queryForObject("select count(*) from refresh_token", Long.class);

        assertThatThrownBy(() -> auth.signup(oldToken, visitorId, request))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(AuthErrorCode.AUTH_SIGNUP_SESSION_INVALID));

        assertThat(memberQuery.findByKakaoSubject(subject)).isEmpty();
        assertThat(db.queryForObject("select count(*) from refresh_token", Long.class))
                .isEqualTo(sessionsBefore);

        // 같은 방문자가 같은 카카오 계정으로 다시 인증한 상황
        String newToken = issueSignupToken(visitorId, "after-unlink");
        assertThat(newToken).isNotEqualTo(oldToken);

        var signup = auth.signup(newToken, visitorId, request);

        assertThat(signup.refreshToken()).isNotBlank();
        long memberId = memberQuery.findByKakaoSubject(subject).orElseThrow().id();
        assertThat(db.queryForObject("select count(*) from refresh_token where member_id = ?", Long.class, memberId))
                .isOne();
    }

    private String issueSignupToken(String visitorId, String authorizationCode) {
        URI location = auth.start("/", null, visitorId);
        String state =
                UriComponentsBuilder.fromUri(location).build().getQueryParams().getFirst("state");

        var callback = auth.callback(state, authorizationCode, null, visitorId);
        assertThat(callback.cookieName()).isEqualTo("kakao_signup");
        assertThat(callback.cookieValue()).isNotBlank();
        return callback.cookieValue();
    }
}
