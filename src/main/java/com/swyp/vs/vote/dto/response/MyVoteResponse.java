package com.swyp.vs.vote.dto.response;

import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import java.util.List;

public record MyVoteResponse(String side, List<SelectedReason> selectedReasons) {

    public record SelectedReason(String reasonId, String body) {}

    public static MyVoteResponse from(int decisionValue, List<ReasonOptionSummary> selectedReasons) {
        if (decisionValue < 0 || decisionValue > 10) {
            throw new IllegalArgumentException("판결값은 0부터 10 사이여야 합니다.");
        }

        String side;
        if (decisionValue > 5) {
            side = "A";
        } else if (decisionValue < 5) {
            side = "B";
        } else {
            side = "NEUTRAL"; // 정도형 5점 = NEUTRAL
        }

        List<SelectedReason> reasons = selectedReasons.stream()
                .map(reason -> new SelectedReason(reason.publicId(), reason.body()))
                .toList();

        return new MyVoteResponse(side, reasons);
    }
}
