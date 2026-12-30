package com.swyp.vs.ai.dto.response;

import com.swyp.vs.ai.domain.Side;
import java.util.List;

/** @param title 제목을 함께 만들었을 때만 있고, 이유만 만들었으면 null */
public record ReasonSuggestionResponse(String title, List<Reason> reasonOptions, int remainingToday) {

    @Override
    public String toString() {
        return "ReasonSuggestionResponse[]";
    }

    public record Reason(Side side, String body) {

        @Override
        public String toString() {
            return "Reason[" + side + "]";
        }
    }
}
