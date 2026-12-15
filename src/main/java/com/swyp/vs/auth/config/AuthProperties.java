package com.swyp.vs.auth.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        @NotNull(message = "AUTH_FRONTEND_ORIGIN은 필수입니다.") URI frontendOrigin,

        @NotNull(message = "AUTH_SIGNUP_TTL은 필수입니다.") Duration signupTtl,

        @NotNull(message = "AUTH_REFRESH_TTL은 필수입니다.") Duration refreshTtl,

        @Valid @NotNull(message = "약관 버전 설정은 필수입니다.") AgreementVersions agreements) {

    /**
     * 프론트엔드 Origin은 HTTP 또는 HTTPS 형식이어야 한다.
     * 경로, 쿼리 문자열, 사용자 정보는 허용하지 않는다.
     */
    @AssertTrue(message = "AUTH_FRONTEND_ORIGIN은 유효한 HTTP 또는 HTTPS Origin이어야 합니다.")
    public boolean isFrontendOriginValid() {

        if (frontendOrigin == null) {
            return true;
        }

        String scheme = frontendOrigin.getScheme();

        return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                && frontendOrigin.getHost() != null
                && frontendOrigin.getRawPath().isEmpty()
                && frontendOrigin.getRawQuery() == null
                && frontendOrigin.getRawFragment() == null
                && frontendOrigin.getRawUserInfo() == null
                && frontendOrigin.getPort() != 0
                && frontendOrigin.getPort() <= 65535;
    }

    /**
     * 가입 대기 토큰의 유효기간은 0보다 커야 한다.
     */
    @AssertTrue(message = "AUTH_SIGNUP_TTL은 0보다 커야 합니다.")
    public boolean isSignupTtlValid() {

        return signupTtl == null || signupTtl.isPositive();
    }

    /**
     * Refresh Token의 유효기간은 0보다 커야 한다.
     */
    @AssertTrue(message = "AUTH_REFRESH_TTL은 0보다 커야 합니다.")
    public boolean isRefreshTtlValid() {

        return refreshTtl == null || refreshTtl.isPositive();
    }

    /**
     * 회원가입 시 검증할 필수 약관 버전
     */
    public record AgreementVersions(
            @NotBlank(message = "AUTH_MINIMUM_AGE_VERSION은 필수입니다.")
            String minimumAge,

            @NotBlank(message = "AUTH_TERMS_VERSION은 필수입니다.")
            String terms,

            @NotBlank(message = "AUTH_PRIVACY_VERSION은 필수입니다.")
            String privacy) {}
}
