package com.swyp.vs.vote.dto.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReasonResultResponseTest {

    private static ReasonOptionSummary option(long id, String side) {
        return new ReasonOptionSummary(id, "option-" + id, side, "이유 " + id);
    }

    @Test
    void 정도형은_쪽과_무관하게_한_목록으로_정렬하고_비율은_전체_선택_수로_나눈다() {
        var options = List.of(option(1, "A"), option(2, "A"), option(3, "B"), option(4, "COMMON"));

        var results = ReasonResultResponse.from("SCALE", options, Map.of(1L, 1L, 3L, 5L, 4L, 4L));

        assertThat(results)
                .extracting(
                        ReasonResultResponse::publicId,
                        ReasonResultResponse::side,
                        ReasonResultResponse::selectedCount,
                        ReasonResultResponse::percentage)
                .containsExactly(
                        tuple("option-3", "B", 5L, 50.0),
                        tuple("option-4", "COMMON", 4L, 40.0),
                        tuple("option-1", "A", 1L, 10.0),
                        tuple("option-2", "A", 0L, 0.0));
    }

    @Test
    void 양자택일은_A와_B를_따로_정렬하고_비율도_쪽별로_나눈다() {
        var options = List.of(option(1, "A"), option(2, "A"), option(3, "B"));

        var results = ReasonResultResponse.from("BINARY", options, Map.of(1L, 1L, 2L, 3L, 3L, 6L));

        assertThat(results)
                .extracting(
                        ReasonResultResponse::publicId,
                        ReasonResultResponse::selectedCount,
                        ReasonResultResponse::percentage)
                .containsExactly(
                        tuple("option-2", null, 75.0), tuple("option-1", null, 25.0), tuple("option-3", null, 100.0));
    }

    @Test
    void 아무도_이유를_고르지_않았으면_비율이_없다() {
        assertThat(ReasonResultResponse.from("SCALE", List.of(option(1, "A")), Map.of()))
                .extracting(ReasonResultResponse::percentage)
                .containsOnlyNulls();
    }
}
