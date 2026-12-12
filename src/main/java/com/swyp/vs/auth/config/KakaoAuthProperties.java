package com.swyp.vs.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 인증 요청시 필요한 항목들
 */
@ConfigurationProperties(prefix = "auth.kakao")
public record KakaoAuthProperties(String clientId, String redirectUri, Duration stateTtl, String clientSecret) {}
