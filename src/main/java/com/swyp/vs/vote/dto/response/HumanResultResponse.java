package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swyp.vs.poll.JudgmentRatio;
import java.util.Arrays;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL) // java 객체를 json 으로 바꿀 때 null 값은 제외한다.
public record HumanResultResponse(
        Map<String, Integer> result, // A=4, B=6 (점수 비율)
        Map<String, Long> sideCounts, // A=2, B=2 NEUTRAL=0 (A, B 편의 사람수)
        Map<String, Double> sidePercentages, // A=75, B=25 (중립 제외 A+B 기준), NEUTRAL=20 (전체 대비)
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
        JudgmentRatio ratio = JudgmentRatio.from(10L * a, totalVotes);

        return new HumanResultResponse(Map.of("A", ratio.a(), "B", ratio.b()), Map.of("A", a, "B", b), null, null);
    }

    // 정도형 사연의 humanResult
    private static HumanResultResponse scale(long[] counts, long totalVotes) {
        long b = Arrays.stream(counts, 0, 5).sum(); // 0~4점
        long neutral = counts[5];
        long a = Arrays.stream(counts, 6, 11).sum(); // 6~10점

        long scoreSum = 0;
        for (int score = 0; score < counts.length; score++) {
            scoreSum += score * counts[score];
        }
        JudgmentRatio ratio = JudgmentRatio.from(scoreSum, totalVotes);

        return new HumanResultResponse(
                Map.of("A", ratio.a(), "B", ratio.b()),
                Map.of("A", a, "B", b, "NEUTRAL", neutral),
                // A, B 비율은 중립(5점)을 빼고 A쪽, B쪽 표로만 나눈다(F-07). 중립은 전체 참여자 대비로 따로 보여 준다.
                Map.of(
                        "A", percentage(a, a + b),
                        "B", percentage(b, a + b),
                        "NEUTRAL", percentage(neutral, totalVotes)),
                counts.clone());
    }

    /** 분모가 0이면(모두 중립) 0이다. */
    private static double percentage(long count, long totalVotes) {
        if (totalVotes == 0) {
            return 0;
        }
        return Math.round(1000.0 * count / totalVotes) / 10.0;
    }
}
