package com.swyp.vs.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 회원별 하루(KST) AI 이유 생성 상한. 성공 대기 합계와 실패 대기 합계를 따로 둔다. */
@ConfigurationProperties(prefix = "vs.ai")
public record AiLimitProperties(
        @DefaultValue("15") int dailyLimit,
        @DefaultValue("10") int dailyFailureLimit,
        @DefaultValue("10") int textCheckDailyLimit) {}
