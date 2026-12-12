package com.swyp.vs.auth.config;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * origin, kakao_signup과 refresh token 가입시간, 동의약관 버전 정의
 */
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        URI frontendOrigin, Duration signupTtl, Duration refreshTtl, AgreementVersions agreements) {

    public record AgreementVersions(String minimumAge, String terms, String privacy) {}
}
