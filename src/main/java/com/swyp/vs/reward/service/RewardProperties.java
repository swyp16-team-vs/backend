package com.swyp.vs.reward.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 보상 수치. CONVENTIONS에 따라 코드가 아닌 설정값으로 관리한다. */
@Validated
@ConfigurationProperties(prefix = "reward.points")
public record RewardProperties(
        @Valid @NotNull Attendance attendance,
        @Valid @NotNull Poll poll,
        @Valid @NotNull Vote vote) {

    public record Attendance(
            @PositiveOrZero int daily,
            @PositiveOrZero int first,
            @PositiveOrZero int streak7) {}

    public record Poll(
            @PositiveOrZero int first,
            @PositiveOrZero int registration,
            @Positive int dailyRegistrationLimit) {}

    /**
     * @param highUntil 하루 이 순번까지 {@code highBase}, 그 뒤 {@code dailyCap}까지 {@code lowBase}
     * @param dailyCap 이 순번을 넘으면 기본점과 추가 보너스를 모두 주지 않는다
     */
    public record Vote(
            @PositiveOrZero int first,
            @PositiveOrZero int highBase,
            @Positive int highUntil,
            @PositiveOrZero int lowBase,
            @Positive int dailyCap,
            @PositiveOrZero int fullRead,
            @PositiveOrZero int reason,
            @PositiveOrZero int otherOpinion,
            @PositiveOrZero int streak,
            @Positive int streakCount,
            @NotNull Duration streakGap) {}
}
