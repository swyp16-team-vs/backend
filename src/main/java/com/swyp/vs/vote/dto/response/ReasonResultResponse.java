package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record ReasonResultResponse(
        String publicId,
        String side,
        String body,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long selectedCount,
        Double percentage) {

    public static List<ReasonResultResponse> from(
            String judgeType, List<ReasonOptionSummary> options, Map<Long, Long> countByOptionId) {
        boolean scale = switch (judgeType) {
            case "SCALE" -> true;
            case "BINARY" -> false;
            default -> throw new IllegalArgumentException("지원하지 않는 사연 유형: " + judgeType);
        };

        // 정도형은 모두 COMMON이므로 전체 합계, 양자택일형은 A/B 각각의 합계가 된다.
        Map<String, Long> totalBySide = options.stream()
                .collect(Collectors.groupingBy(
                        ReasonOptionSummary::side,
                        Collectors.summingLong(option -> countByOptionId.getOrDefault(option.id(), 0L))));

        Comparator<ReasonOptionSummary> displayOrder = Comparator.comparing(ReasonOptionSummary::side)
                .thenComparing(Comparator.comparingLong(
                                (ReasonOptionSummary option) -> countByOptionId.getOrDefault(option.id(), 0L))
                        .reversed());

        return options.stream()
                .sorted(displayOrder)
                .map(option -> {
                    long count = countByOptionId.getOrDefault(option.id(), 0L);
                    long total = totalBySide.get(option.side());
                    Double percentage = total == 0 ? null : Math.round(1000.0 * count / total) / 10.0;

                    return new ReasonResultResponse(
                            option.publicId(), option.side(), option.body(), scale ? count : null, percentage);
                })
                .toList();
    }
}
