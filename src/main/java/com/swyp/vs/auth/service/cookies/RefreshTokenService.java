package com.swyp.vs.auth.service.cookies;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.domain.RefreshToken;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.auth.service.OpaqueTokens;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer.Identity;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final RefreshTokenRepository refreshTokens;
    private final AuthProperties settings;
    private final MemberQuery members;
    private final JwtAccessTokenIssuer accessTokens;
    private final Clock clock;
    private final WithdrawalGuardRepository withdrawals;

    /**
     * 첫 refresh token 발급
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String issueInitial(long memberId, long deviceId, Instant now) {

        if (!members.lockForSessionChange(memberId)) {
            throw new IllegalStateException("회원을 찾을 수 없어 세션을 발급할 수 없습니다.");
        }
        if (withdrawals.findByMemberIdForUpdate(memberId).isPresent()) {
            throw new BusinessException(AuthErrorCode.AUTH_KAKAO_FAILED);
        }

        return saveNewToken(memberId, deviceId, now, settings.refreshTtl());
    }

    /**
     * 트랜잭션에서 회원과 refresh token 을 lock
     * 기존 리프레시 토큰을 검증하고, 정상이라면 기존 토큰을 사용 처리한 뒤 같은 기기에 새 액세스·리프레시 토큰을 발급한다.
     */
    @Transactional
    public RotationResult rotate(String rawToken) {

        // 토큰이 없거나 정해진 형식과 맞지 않으면 invalid를 반환한다.
        if (rawToken == null || !TOKEN_FORMAT.matcher(rawToken).matches()) {
            return RotationFailure.INVALID;
        }

        // 토큰 원문을 해시, 해시로 토큰 소유회원의 ID 를 조회한다.
        byte[] digest = OpaqueTokens.digest(rawToken);
        Long memberId = refreshTokens.findMemberIdByTokenDigest(digest).orElse(null);

        // 회원이 없으면 오류
        if (memberId == null || !members.lockForSessionChange(memberId)) {
            return RotationFailure.INVALID;
        }

        // 해당 회원에게 탈퇴 기록이 있으면 오류(탈퇴 후 재가입 시 new memberId를 받으므로 문제없음)
        if (withdrawals.findByMemberIdForUpdate(memberId).isPresent()) {
            return RotationFailure.INVALID;
        }

        // refresh token 행을 lock 상태로 조회
        RefreshToken current = refreshTokens.findByTokenDigestForUpdate(digest).orElse(null);
        Instant now = clock.instant();

        // refresh token 이 없으면 INVALID
        if (current == null || !current.getExpiresAt().isAfter(now)) {
            return RotationFailure.INVALID;
        }

        // 아직 만료되지 않은 토큰이 이미 갱신에 사용되었으면 재사용(REUSED)으로 처리
        // 해당 회원의 모든 active refresh token 을 폐기.
        if (current.getRotatedAt() != null) {
            refreshTokens.revokeAllActiveByMemberId(memberId, now);
            return RotationFailure.REUSED;
        }

        // 이미 폐기된 토큰이면 오류
        if (current.getRevokedAt() != null) {
            return RotationFailure.INVALID;
        }

        // 기존 토큰에 갱신 시각을 기록
        current.markRotated(now);
        Duration refreshTtl = settings.refreshTtl();

        // 회원, 기기에 NEW refresh token, access token 발급, 저장, 반환
        String newRefreshToken = saveNewToken(memberId, current.getDeviceId(), now, refreshTtl);
        String accessToken = accessTokens.issue(memberId, current.getDeviceId(), now);
        return new Rotation(accessToken, newRefreshToken, refreshTtl);
    }

    private String saveNewToken(long memberId, long deviceId, Instant now, Duration ttl) {
        String rawToken = OpaqueTokens.newToken();
        refreshTokens.save(new RefreshToken(memberId, deviceId, OpaqueTokens.digest(rawToken), now, now.plus(ttl)));
        return rawToken;
    }

    // Rotate 반환 타입
    public sealed interface RotationResult permits Rotation, RotationFailure {}
    // Rotate 반환타입1 : 성공 결과
    public record Rotation(String accessToken, String refreshToken, Duration refreshTtl) implements RotationResult {}
    // Rotate 반환타입2: 실패 결과
    public enum RotationFailure implements RotationResult {
        INVALID, // 토큰이 없거나, 무효, 만료
        REUSED // 유효기간이 남은 회전 완료 토큰이 다시 제출됨
    }

    /**
     * refresh 쿠키 또는 Bearer JWT 로 현재 기기를 찾아 -> 재발급을 종료한다.
     * 회전과 동일한 회원 행의 lock 을 잡고 해당 기기의 active 토큰만 폐기한다.
     */
    @Transactional
    public void logout(String rawToken, String authorization) {
        Optional<Identity> identity =
                findCookieIdentity(rawToken).or(() -> accessTokens.findBearerIdentity(authorization));

        if (identity.isEmpty()) {
            return;
        }

        Identity session = identity.get();
        if (members.lockForSessionChange(session.memberId())) {
            refreshTokens.revokeActiveByMemberAndDevice(session.memberId(), session.deviceId(), clock.instant());
        }
    }

    /**
     * refresh 쿠키의 해시로 회원과 기기를 식별한다.
     * 회전 직전 쿠키가 도착해도 같은 기기를 찾을 수 있또록 만료 전 회전 토큰을 허용한다.
     */
    private Optional<Identity> findCookieIdentity(String rawToken) {
        if (rawToken == null || !TOKEN_FORMAT.matcher(rawToken).matches()) {
            return Optional.empty();
        }

        Instant now = clock.instant();
        return refreshTokens
                .findByTokenDigest(OpaqueTokens.digest(rawToken))
                .filter(token -> token.getExpiresAt().isAfter(now))
                .filter(token -> token.getRevokedAt() == null || token.getRotatedAt() != null)
                .map(token -> new Identity(token.getMemberId(), token.getDeviceId()));
    }
}
