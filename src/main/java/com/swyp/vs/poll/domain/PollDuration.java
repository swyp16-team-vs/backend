package com.swyp.vs.poll.domain;

import java.time.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum PollDuration {
    HOURS_3(Duration.ofHours(3)),
    HOURS_6(Duration.ofHours(6)),
    HOURS_12(Duration.ofHours(12)),
    HOURS_24(Duration.ofHours(24)),
    DAYS_3(Duration.ofDays(3)),
    WEEK_1(Duration.ofDays(7));

    private final Duration duration;
}
