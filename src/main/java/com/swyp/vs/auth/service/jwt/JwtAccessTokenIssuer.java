package com.swyp.vs.auth.service.jwt;

import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_ACCESS_TOKEN_EXPIRED;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_REQUIRED;

import com.swyp.vs.common.exception.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

@Component
public class JwtAccessTokenIssuer {

    private static final JwsHeader HEADER = JwsHeader.with(MacAlgorithm.HS256).build();

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String DEVICE_ID_CLAIM = "device_id";

    private static final String EXPIRED_TOKEN_CODE = "access_token_expired";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration accessTtl;
    private final JwtDecoder decoder;

    /**
     * JWT 액세스 토큰을 발급하고 검증하는 데 사용할
     * encoder와 decoder를 준비한다.
     */
    public JwtAccessTokenIssuer(
            @Value("${auth.jwt.secret}") String secret,
            @Value("${auth.jwt.issuer}") String issuer,
            @Value("${auth.jwt.access-ttl}") Duration accessTtl,
            Clock clock) {

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException(
                "JWT_ISSUER는 필수입니다.");
        }

        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException(
                "JWT_SECRET은 필수입니다.");
        }

        byte[] key;

        try {
            key = Base64.getDecoder().decode(secret);

        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                "JWT_SECRET은 Base64 형식이어야 합니다.");
        }

        if (key.length < 32) {
            throw new IllegalArgumentException(
                "JWT_SECRET은 Base64 디코딩 후 최소 32바이트여야 합니다.");
        }

        if (accessTtl == null || !accessTtl.isPositive()) {
            throw new IllegalArgumentException(
                "JWT_ACCESS_TTL은 0보다 커야 합니다.");
        }

        this.issuer = issuer;
        this.accessTtl = accessTtl;

        var signingKey = new SecretKeySpec(key, "HmacSHA256");

        this.encoder = NimbusJwtEncoder.withSecretKey(signingKey).build();

        var jwtDecoder = NimbusJwtDecoder.withSecretKey(signingKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        // JWT 시간 검증
        var timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);

        // JWT 발급자 검증
        var issuerValidator = new JwtIssuerValidator(issuer);



        // 토큰 만료 오류를 별도로 구분한다.
        OAuth2TokenValidator<Jwt> validator = jwt -> {

            // 1. JWT 발급자 검증
            var issuerResult = issuerValidator.validate(jwt);

            if (issuerResult.hasErrors()) {
                return issuerResult;
            }

            // 2. JWT 만료 시각 검증
            Instant expiresAt = jwt.getExpiresAt();

            if (expiresAt != null && !expiresAt.isAfter(clock.instant())) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error(EXPIRED_TOKEN_CODE));
            }

            // 3. JWT 시간 검증 유지
            return timestamps.validate(jwt);
        };

        jwtDecoder.setJwtValidator(validator);

        this.decoder = jwtDecoder;
    }

    /**
     * Authorization 헤더의 Bearer JWT를 검증한다.
     *
     * 인증에 실패하면 Optional.empty()를 반환한다.
     * 기존 로그아웃 등의 선택적 인증에서 사용한다.
     */
    public Optional<Identity> findBearerIdentity(String authorization) {
        try {
            return Optional.of(requireBearerIdentity(authorization));
        } catch (BusinessException e) {
            return Optional.empty();
        }
    }

    /**
     * 추가: 로그인이 필수인 API에서 사용하는 인증 메서드.
     *
     * 정상 토큰이면 회원 ID와 기기 ID를 반환한다.
     * 인증 실패 시 원인에 따라 비즈니스 예외를 발생시킨다.
     */
    public Identity requireBearerIdentity(String authorization) {

        // Authorization 헤더 존재 여부 및 Bearer 형식 검증
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {

            throw new BusinessException(AUTH_REQUIRED);
        }

        try {
            // Bearer 접두사를 제거하고 JWT 검증
            Jwt jwt = decoder.decode(authorization.substring(BEARER_PREFIX.length()));

            // 만료 시각이 없는 토큰은 허용하지 않는다.
            if (jwt.getExpiresAt() == null) {
                throw new BusinessException(AUTH_REQUIRED);
            }

            // 회원 ID와 기기 ID 추출
            long memberId = Long.parseLong(jwt.getSubject());

            long deviceId = Long.parseLong(jwt.getClaimAsString(DEVICE_ID_CLAIM));

            // 회원 ID와 기기 ID 유효성 검증
            if (memberId <= 0 || deviceId <= 0) {
                throw new BusinessException(AUTH_REQUIRED);
            }

            return new Identity(memberId, deviceId);

        } catch (JwtValidationException e) {

            // JWT 검증 실패 원인이 토큰 만료인지 확인
            boolean expired = e.getErrors().stream().anyMatch(error -> EXPIRED_TOKEN_CODE.equals(error.getErrorCode()));

            if (expired) {
                throw new BusinessException(AUTH_ACCESS_TOKEN_EXPIRED);
            }

            throw new BusinessException(AUTH_REQUIRED);

        } catch (JwtException | IllegalArgumentException e) {

            // JWT 서명 오류, 잘못된 형식, 식별값 파싱 오류
            throw new BusinessException(AUTH_REQUIRED);
        }
    }

    /**
     * 가입 또는 토큰 재발급에 사용할 Access Token을 발급한다.
     * 회원 ID와 기기 ID를 서명된 클레임에 담는다.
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

    // 검증된 Access Token에 담긴 회원과 기기의 식별값
    public record Identity(long memberId, long deviceId) {}
}
