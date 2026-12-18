package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Arrays;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL) // java 객체를 json 으로 바꿀 때 null 값은 제외한다.
public record HumanResultResponse(
        Map<String, Integer> result,
        Map<String, Long> sideCounts,
        Map<String, Double> sidePercentages,
        long[] distribution) {

    /** countsByScore의 인덱스는 0~10점, 각 값은 해당 점수의 득표 수. */
    public static HumanResultResponse from(String judgeType, long[] countsByScore) {
        if (countsByScore.length != 11) {
            throw new IllegalArgumentException("판결 분포는 0~10점의 11개 값이어야 합니다.");
        }

        long totalVotes = Arrays.stream(countsByScore).sum();
        if (totalVotes == 0) {
            return null;
        }

        return switch (judgeType) {
            case "BINARY" -> binary(countsByScore, totalVotes);
            case "SCALE" -> scale(countsByScore, totalVotes);
            default -> throw new IllegalArgumentException("지원하지 않는 사연 유형: " + judgeType);
        };
    }

    // 양자택일 사연의 humanResult
    private static HumanResultResponse binary(long[] counts, long totalVotes) {
        long a = counts[10];
        long b = counts[0];
        int aShare = (int) Math.round(10.0 * a / totalVotes);

        return new HumanResultResponse(Map.of("A", aShare, "B", 10 - aShare), Map.of("A", a, "B", b), null, null);
    }

    // 정도현 사연의 humanResult
    private static HumanResultResponse scale(long[] counts, long totalVotes) {
        long b = Arrays.stream(counts, 0, 5).sum(); // 0~4점
        long neutral = counts[5];
        long a = Arrays.stream(counts, 6, 11).sum(); // 6~10점

        long scoreSum = 0;
        for (int score = 0; score < counts.length; score++) {
            scoreSum += score * counts[score];
        }
        int aShare = (int) Math.round((double) scoreSum / totalVotes);

        return new HumanResultResponse(
                Map.of("A", aShare, "B", 10 - aShare),
                Map.of("A", a, "B", b, "NEUTRAL", neutral),
                Map.of(
                        "A", percentage(a, totalVotes),
                        "B", percentage(b, totalVotes),
                        "NEUTRAL", percentage(neutral, totalVotes)),
                counts.clone());
    }

    private static double percentage(long count, long totalVotes) {
        return Math.round(1000.0 * count / totalVotes) / 10.0;
    }
}
