package com.swyp.vs.auth.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "auth.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT_SECRET은 필수입니다.") String secret,

        @NotBlank(message = "JWT_ISSUER는 필수입니다.") String issuer,

        @NotNull(message = "JWT_ACCESS_TTL은 필수입니다.") Duration accessTtl) {

    @AssertTrue(message = "JWT_SECRET은 Base64 형식이어야 합니다.")
    public boolean isSecretBase64Valid() {
        if (secret == null || secret.isBlank()) {
            return true; // @NotBlank에서 처리
        }

        try {
            Base64.getDecoder().decode(secret);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @AssertTrue(message = "JWT_SECRET은 디코딩 후 최소 32바이트여야 합니다.")
    public boolean isSecretLongEnough() {
        if (secret == null || secret.isBlank()) {
            return true; // @NotBlank에서 처리
        }

        try {
            return Base64.getDecoder().decode(secret).length >= 32;
        } catch (IllegalArgumentException e) {
            return true; // Base64 형식 오류는 위 검증에서 처리
        }
    }

    @AssertTrue(message = "JWT_ACCESS_TTL은 0보다 커야 합니다.")
    public boolean isAccessTtlPositive() {
        return accessTtl == null || accessTtl.isPositive();
    }

    /**
     * 설정 객체 출력 시 인증 키가 로그에 노출되지 않도록 한다.
     */
    @Override
    public String toString() {
        return "JwtProperties[secret=REDACTED]";
    }

}
