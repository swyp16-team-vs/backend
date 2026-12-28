package com.swyp.vs.auth.service;

import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_REQUIRED;

import com.swyp.vs.auth.WithdrawalQuery;
import com.swyp.vs.auth.domain.WithdrawalGuard;
import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WithdrawalService implements WithdrawalQuery { // 공통 탈퇴 접수

    private final OauthLoginAttemptRepository attempts;
    private final RefreshTokenRepository refreshTokens;
    private final MemberQuery members;
    private final Clock clock;
    private final WithdrawalGuardRepository withdrawals;
    private final SecretKeySpec digestKey;

    /**
     * 탈퇴 식별값 생성에 사용할 HMAC 키를 서버 시작 시 검증한다.
     */
    public WithdrawalService(
            OauthLoginAttemptRepository attempts,
            RefreshTokenRepository refreshTokens,
            WithdrawalGuardRepository withdrawals,
            MemberQuery members,
            Clock clock,
            @Value("${auth.kakao.withdrawal-digest-secret}") String digestSecret) {

        this.attempts = attempts;
        this.refreshTokens = refreshTokens;
        this.withdrawals = withdrawals;
        this.members = members;
        this.clock = clock;
        this.digestKey = createDigestKey(digestSecret);
    }

    /**
     * 회원 ID로 탈퇴 접수 기록이 있는지 확인한다.
     * 회원 삭제가 끝나기 전에도 보호 API에서 기존 토큰을 거부할 수 있다.
     */
    @Transactional(readOnly = true)
    public boolean isWithdrawalRequested(long memberId) {

        return withdrawals.existsByMemberId(memberId);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireNotWithdrawing(long memberId) {
        if (withdrawals.existsByMemberId(memberId)) {
            throw new BusinessException(AUTH_REQUIRED);
        }
    }

    /**
     * 가입할 카카오 회원번호를 탈퇴 당시와 같은 키로 변환한다.
     * 현재 시각보다 뒤에 만료되는 기록이 있으면 첫 보너스를 제한한다.
     */
    @Transactional(readOnly = true)
    public boolean bonusRestricted(String subject, Instant now) {

        return withdrawals.existsBySubjectDigestAndExpiresAtAfter(digestSubject(subject), now);
    }

    /**
     * 인증된 회원 ID로 카카오 회원번호를 조회하고 kakao_signup 토큰(회원가입 대기 토큰)을 무효화한다.
     * 공통 접수 트랜잭션이 끝난 뒤 컨트롤러가 후속 처리를 시작한다.
     */
    @Transactional
    public void requestWithdrawal(long memberId) {

        String subject =
                members.findWithdrawalSubject(memberId).orElseThrow(() -> new BusinessException(AUTH_REQUIRED));

        Instant now = clock.instant();

        attempts.invalidatePendingSignupTokens(subject, now);

        register(memberId, subject, now, Source.MEMBER); // 회원 행을 먼저 잠그고 기존 탈퇴 기록을 재사용하거나 한 건만 생성한다.
    }

    /**
     * 검증된 웹훅의 카카오 회원번호로 가입 대기 토큰부터 무효화한다.
     * 기존 회원이 있으면 연결 해제가 이미 확인된 상태로 접수한다.
     */
    @Transactional(timeout = 2) // 카카오 웹훅은 3초 이내에 응답해야한다는 규칙
    public Optional<Long> acceptKakaoUnlink(String subject, Instant received) {

        Instant now = clock.instant();

        // 이전 웹훅 재처리 시 이후에 발급한 가입 토큰은 보존한다.
        attempts.invalidateAtUnlink(subject, now, received);

        return members.findAtUnlink(subject, received).map(account -> {
            register(account.id(), subject, now, Source.KAKAO_WEBHOOK);

            return account.id();
        });
    }

    /**
     * 회원 행을 먼저 잠그고 기존 탈퇴 기록을 재사용하거나 한 건만 생성한다.
     * 웹훅이면 연결 해제를 표시하고 두 경로 모두 사연을 숨기고 전체 세션을 폐기한다.
     */
    private void register(long memberId, String subject, Instant now, Source source) {

        // member 비관적 lock : 회원이 여러 요청을 동시에 보낼 수 있기 때문.
        if (!members.lockForSessionChange(memberId)) {
            return;
        }

        // withdrawal_guard 기록 있으면 사용, 없으면 생성 => 멱등성
        var guard = withdrawals
                .findByMemberIdForUpdate(memberId)
                .orElseGet(() -> withdrawals.save(WithdrawalGuard.request(memberId, digestSubject(subject), now)));

        // 카카오 웹훅이면 unlink
        if (source == Source.KAKAO_WEBHOOK) {
            guard.confirmUnlink(now);
        }

        // 회원이 쓴 사연들 모두 숨김처리
        members.hideAuthoredPolls(memberId);

        // 회원의 refresh token 들 모두 폐기
        refreshTokens.revokeAllActiveByMemberId(memberId, now);
    }

    private enum Source {
        MEMBER,
        KAKAO_WEBHOOK
    }

    /**
     * 카카오 회원번호를 HMAC-SHA-256 식별값으로 변환한다.
     */
    byte[] digestSubject(String subject) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(digestKey);

            return mac.doFinal(subject.getBytes(StandardCharsets.UTF_8));

        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("탈퇴 식별값을 생성할 수 없습니다.", e);
        }
    }
    /**
     * Base64 형식과 최소 키 길이를 검증한 뒤 HMAC 키를 생성한다.
     */
    private static SecretKeySpec createDigestKey(String digestSecret) {

        if (digestSecret == null || digestSecret.isBlank()) {
            throw new IllegalArgumentException("KAKAO_WITHDRAWAL_DIGEST_SECRET은 필수입니다.");
        }

        byte[] key;

        try {
            key = Base64.getDecoder().decode(digestSecret);

        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("KAKAO_WITHDRAWAL_DIGEST_SECRET은 Base64 형식이어야 합니다.");
        }

        if (key.length < 32) {
            throw new IllegalArgumentException("KAKAO_WITHDRAWAL_DIGEST_SECRET은 Base64 디코딩 후 최소 32바이트여야 합니다.");
        }

        return new SecretKeySpec(key, "HmacSHA256");
    }
}
