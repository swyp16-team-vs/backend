package com.swyp.vs.auth.service.oauth;

import com.swyp.vs.auth.domain.WithdrawalGuard;
import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.member.MemberQuery;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KakaoUnlinkService {
    private final OauthLoginAttemptRepository attempts;
    private final RefreshTokenRepository refreshTokens;
    private final MemberQuery members;
    private Clock clock;
    private final WithdrawalGuardRepository withdrawals;
    private final String digestSecret;

    public KakaoUnlinkService(
            OauthLoginAttemptRepository attempts,
            RefreshTokenRepository refreshTokens,
            WithdrawalGuardRepository withdrawals,
            MemberQuery members,
            Clock clock,
            @Value("${auth.kakao.withdrawal-digest-secret:}") String digestSecret) {
        this.attempts = attempts;
        this.refreshTokens = refreshTokens;
        this.withdrawals = withdrawals;
        this.members = members;
        this.clock = clock;
        this.digestSecret = digestSecret;
    }

    @Transactional(readOnly = true)
    public boolean isWithdrawalRequested(long memberId) {
        return withdrawals.existsByMemberId(memberId);
    }

    /**
     * kakao_signup(회원가입 대기) 토큰을 무효화, 기존 회원의 탈퇴와 refresh token 폐기한다.
     */
    @Transactional(timeout = 2)
    public void accept(String subject) {
        attempts.invalidatePendingSignupTokens(subject, clock.instant());

        var account = members.findByKakaoSubject(subject);
        if (account.isEmpty()) {
            return;
        }
        long memberId = account.get().id();
        members.lockForSessionChange(memberId);
        if (withdrawals.findByMemberIdForUpdate(memberId).isPresent()) {
            return;
        }

        Instant now = clock.instant();
        withdrawals.save(WithdrawalGuard.request(memberId, digestSubject(subject), now));
        refreshTokens.revokeAllActiveByMemberId(memberId, now);
    }

    /**
     * 카카오 회원번호를 암호화하여 기록
     */
    private byte[] digestSubject(String subject) {
        byte[] key = Base64.getDecoder().decode(digestSecret);
        if (key.length < 32) {
            throw new IllegalStateException("탈퇴 식별값 HMAC 키는 최소 32바이트여야 합니다.");
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(subject.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("탈퇴 식별값을 생성할 수 없습니다.", e);
        }
    }
}
