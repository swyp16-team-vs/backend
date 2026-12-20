package com.swyp.vs.vote.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 마감 판정 배치 설정.
 *
 * @param minVotes 마감 시 전체 표(중립 포함)가 이 수 이상인 사연만 마감 뱃지를 판정한다
 * @param grace 마감 시각이 이만큼 지난 사연만 처리한다. 마감 직전에 사연을 잠근 투표가 커밋될 시간이다
 * @param batchSize 한 번에 처리할 사연 수
 */
@Validated
@ConfigurationProperties(prefix = "vote.finalization")
public record PollFinalizationProperties(
        @Positive int minVotes,
        @NotNull Duration grace,
        @Positive int batchSize) {}
