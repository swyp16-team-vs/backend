package com.swyp.vs.reward.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 보상 수치. CONVENTIONS에 따라 코드가 아닌 설정값으로 관리한다. */
@Validated
@ConfigurationProperties(prefix = "reward.points")
public record RewardProperties(@Valid @NotNull Attendance attendance) {

    public record Attendance(
            @PositiveOrZero int daily,
            @PositiveOrZero int first,
            @PositiveOrZero int streak7) {}
}
