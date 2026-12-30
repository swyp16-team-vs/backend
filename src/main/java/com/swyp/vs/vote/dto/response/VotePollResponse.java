package com.swyp.vs.vote.dto.response;

import com.swyp.vs.poll.PollQuery.VotePoll;
import java.time.Instant;
import java.util.Map;

public record VotePollResponse(
        String slug,
        String title,
        String category,
        String judgeType,
        String status,
        Instant closesAt,
        Map<String, String> options) {

    public static VotePollResponse from(VotePoll poll, Instant now) {
        var summary = poll.summary();
        Instant closesAt = summary.expiresAt();

        return new VotePollResponse(
                poll.slug(),
                poll.title(),
                categoryLabel(poll.category()),
                summary.judgeType(),
                now.isBefore(closesAt) ? "OPEN" : "CLOSED",
                closesAt,
                Map.of("A", poll.optionA(), "B", poll.optionB()));
    }

    private static String categoryLabel(String category) {
        return switch (category) {
            case "FRIEND" -> "우정";
            case "LOVE" -> "연애";
            case "FAMILY" -> "가족";
            case "SCHOOL" -> "학교";
            case "WORK" -> "직장";
            case "DAILY" -> "일상";
            case "HOBBY" -> "취미";
            case "HUMOR" -> "유머";
            case "ETC" -> "기타";
            default -> throw new IllegalArgumentException("지원하지 않는 카테고리: " + category);
        };
    }
}
