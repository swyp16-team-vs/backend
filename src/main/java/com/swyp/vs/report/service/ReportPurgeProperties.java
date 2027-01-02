package com.swyp.vs.report.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Period;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 신고와 제재 기록 파기 설정.
 *
 * @param retention 신고는 접수 시각, 제재는 결정 시각부터 보관하는 기간 (개인정보 처리방침 제3조)
 * @param batchSize 한 트랜잭션에서 지울 최대 건수
 */
@Validated
@ConfigurationProperties(prefix = "vs.report.purge")
public record ReportPurgeProperties(
        @NotNull Period retention, @Positive int batchSize) {

    public ReportPurgeProperties {
        if (retention != null && (retention.isZero() || retention.isNegative())) {
            throw new IllegalArgumentException("보관 기간은 0보다 커야 합니다.");
        }
    }
}
