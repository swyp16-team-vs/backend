package com.swyp.vs.poll.domain;

import java.time.Instant;

public final class PollFixtures {

    public static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");

    private PollFixtures() {}

    public static Poll poll() {
        return poll("오늘 점심 뭐 먹을까?", "짜장면", "짬뽕", "");
    }

    static Poll poll(String title, String optionA, String optionB, String body) {
        return Poll.create(
                null,
                null,
                title,
                Category.DAILY,
                JudgeType.BINARY,
                optionA,
                optionB,
                body,
                PollDuration.HOURS_24,
                NOW);
    }
}
