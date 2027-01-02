package com.swyp.vs.ai.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Period;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * AI 호출 기록 파기 설정.
 *
 * @param retention 요청 시각부터 보관하는 기간 (개인정보 처리방침 제3조)
 * @param batchSize 한 트랜잭션에서 지울 최대 건수
 */
@Validated
@ConfigurationProperties(prefix = "vs.ai.call-purge")
public record AiCallPurgeProperties(
        @NotNull Period retention, @Positive int batchSize) {

    public AiCallPurgeProperties {
        // 0 이하면 오늘 기록까지 지워 하루 상한이 풀린다.
        if (retention != null && (retention.isZero() || retention.isNegative())) {
            throw new IllegalArgumentException("보관 기간은 0보다 커야 합니다.");
        }
    }
}
