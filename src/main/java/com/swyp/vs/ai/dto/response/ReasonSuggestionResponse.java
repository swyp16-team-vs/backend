package com.swyp.vs.ai.dto.response;

import com.swyp.vs.ai.domain.Side;
import java.util.List;

public record ReasonSuggestionResponse(List<Reason> reasonOptions, int remainingToday) {

    public record Reason(Side side, String body) {

        @Override
        public String toString() {
            return "Reason[" + side + "]";
        }
    }
}
