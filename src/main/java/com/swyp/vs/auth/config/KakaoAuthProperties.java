package com.swyp.vs.auth.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "auth.kakao")
public record KakaoAuthProperties(
        @NotBlank(message = "KAKAO_CLIENT_ID는 필수입니다.") String clientId,

        @NotBlank(message = "KAKAO_REDIRECT_URI는 필수입니다.") String redirectUri,

        @NotNull(message = "KAKAO_STATE_TTL은 필수입니다.") Duration stateTtl,

        String clientSecret,

        @NotBlank(message = "KAKAO_APP_ID는 필수입니다.") String appId,

        @NotBlank(message = "KAKAO_PRIMARY_ADMIN_KEY는 필수입니다.")
        String primaryAdminKey,

        @NotBlank(message = "KAKAO_WITHDRAWAL_DIGEST_SECRET은 필수입니다.")
        String withdrawalDigestSecret) {

    /**
     * 카카오 로그인 콜백 주소의 기본 형식을 검증한다.
     */
    @AssertTrue(message = "KAKAO_REDIRECT_URI는 유효한 HTTP 또는 HTTPS 주소여야 합니다.")
    public boolean isRedirectUriValid() {

        if (redirectUri == null || redirectUri.isBlank()) {
            return true;
        }

        try {
            URI uri = URI.create(redirectUri);

            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && uri.getRawFragment() == null
                    && uri.getPort() != 0
                    && uri.getPort() <= 65535;

        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * OAuth state 유효기간은 0보다 커야 한다.
     */
    @AssertTrue(message = "KAKAO_STATE_TTL은 0보다 커야 합니다.")
    public boolean isStateTtlValid() {

        return stateTtl == null || stateTtl.isPositive();
    }

    /**
     * 설정 객체 출력 시 인증 키가 로그에 노출되지 않도록 한다.
     */
    @Override
    public String toString() {
        return "KakaoAuthProperties[credentials=REDACTED]";
    }
}
