package com.swyp.vs.vote.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HumanResultResponseTest {

    @Test
    void 정도형_A_B_비율은_중립을_빼고_나누고_중립은_전체_대비다() {
        long[] counts = new long[11];
        counts[8] = 6; // A쪽
        counts[2] = 2; // B쪽
        counts[5] = 2; // 중립

        HumanResultResponse result = HumanResultResponse.from("SCALE", counts);

        assertThat(result.sidePercentages())
                .containsEntry("A", 75.0)
                .containsEntry("B", 25.0)
                .containsEntry("NEUTRAL", 20.0);
    }

    @Test
    void 모두_중립이면_A_B_비율은_0이고_중립은_100이다() {
        long[] counts = new long[11];
        counts[5] = 3;

        HumanResultResponse result = HumanResultResponse.from("SCALE", counts);

        assertThat(result.sidePercentages())
                .containsEntry("A", 0.0)
                .containsEntry("B", 0.0)
                .containsEntry("NEUTRAL", 100.0);
    }
}
