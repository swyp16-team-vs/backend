package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;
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

        // 양자택일은 고른 쪽의 이유만 고를 수 있어 A, B를 따로 집계하고, 정도형은 모든 이유를 한 목록으로 집계한다.
        Function<ReasonOptionSummary, String> group = option -> scale ? "" : option.side();
        ToLongFunction<ReasonOptionSummary> countOf = option -> countByOptionId.getOrDefault(option.id(), 0L);
        Map<String, Long> totalByGroup =
                options.stream().collect(Collectors.groupingBy(group, Collectors.summingLong(countOf)));

        Comparator<ReasonOptionSummary> displayOrder = Comparator.comparing(group)
                .thenComparing(Comparator.comparingLong(countOf).reversed());

        return options.stream()
                .sorted(displayOrder)
                .map(option -> {
                    long count = countOf.applyAsLong(option);
                    long total = totalByGroup.get(group.apply(option));
                    Double percentage = total == 0 ? null : Math.round(1000.0 * count / total) / 10.0;

                    return new ReasonResultResponse(
                            option.publicId(), option.side(), option.body(), scale ? count : null, percentage);
                })
                .toList();
    }
}
