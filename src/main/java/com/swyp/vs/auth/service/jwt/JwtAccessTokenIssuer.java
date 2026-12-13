package com.swyp.vs.auth.service.jwt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

@Component
public class JwtAccessTokenIssuer {
    private static final JwsHeader HEADER = JwsHeader.with(MacAlgorithm.HS256).build();
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String DEVICE_ID_CLAIM = "device_id";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration accessTtl;
    private final JwtDecoder decoder;

    /**
     * JWT 액세스 토큰을 발급하고 검증하는 데 쓸 encoder와 decoder를 준비
     */
    public JwtAccessTokenIssuer(
            @Value("${auth.jwt.secret}") String secret,
            @Value("${auth.jwt.issuer}") String issuer,
            @Value("${auth.jwt.access-ttl}") Duration accessTtl,
            Clock clock) {

        byte[] key = Base64.getDecoder().decode(secret);

        if (key.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET은 Base64 디코딩 후 최소 32바이트여야 합니다.");
        }
        if (accessTtl.isZero() || accessTtl.isNegative()) {
            throw new IllegalArgumentException("Access Token 유효기간은 0보다 커야 합니다.");
        }

        this.issuer = issuer;
        this.accessTtl = accessTtl;

        var signingKey = new SecretKeySpec(key, "HmacSHA256");
        this.encoder = NimbusJwtEncoder.withSecretKey(signingKey).build();

        var jwtDecoder = NimbusJwtDecoder.withSecretKey(signingKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        var timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);
        jwtDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps, new JwtIssuerValidator(issuer)));
        this.decoder = jwtDecoder;
    }

    /**
     * Authorization 헤더의 Bearer JWT를 검증하고 회원 ID와 기기 ID를 반환한다.
     * 헤더가 없거나 서명, 발급자, 만료 시각 또는 식별값이 유효하지 않으면 빈 값을 반환한다.
     */
    public Optional<Identity> findBearerIdentity(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return Optional.empty();
        }

        try {
            Jwt jwt = decoder.decode(authorization.substring(BEARER_PREFIX.length()));
            if (jwt.getExpiresAt() == null) {
                return Optional.empty();
            }

            long memberId = Long.parseLong(jwt.getSubject());
            long deviceId = Long.parseLong(jwt.getClaimAsString(DEVICE_ID_CLAIM));

            if (memberId <= 0 || deviceId <= 0) {
                return Optional.empty();
            }
            return Optional.of(new Identity(memberId, deviceId));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * 가입 또는 토큰 재발급에 사용할 Access Token을 발급한다.
     * 회원 ID와 기기 ID를 서명된 클레임에 담아 현재 기기 로그아웃에 사용한다.
     */
    public String issue(long memberId, long deviceId, Instant issuedAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(Long.toString(memberId))
                .claim(DEVICE_ID_CLAIM, Long.toString(deviceId))
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(accessTtl))
                .build();

        return encoder.encode(JwtEncoderParameters.from(HEADER, claims)).getTokenValue();
    }

    // 검증된 access token 에 담긴 회원과 기기의 식별값이다.
    public record Identity(long memberId, long deviceId) {}
}
