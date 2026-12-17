package com.swyp.vs.ai.dto.request;

import com.swyp.vs.ai.domain.JudgeType;
import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.common.validation.CodePoints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 본문이 로그에 남지 않도록 toString을 가린다. */
@ValidReasonScope
public record ReasonSuggestionRequest(
        @NotNull @CodePoints(min = 2, max = 100) String title,
        @NotNull JudgeType judgeType,
        @NotNull @CodePoints(min = 1, max = 100) String optionA,
        @NotNull @CodePoints(min = 1, max = 100) String optionB,
        @CodePoints(max = 3000) String body,
        ReasonScope scope,
        Side side,
        List<@Valid ExistingReason> existingReasonOptions) {

    public ReasonSuggestionRequest {
        body = body == null ? "" : body;
        scope = scope == null ? ReasonScope.ALL : scope;
        // 전체 생성에는 쓰지 않는 값이다.
        side = scope == ReasonScope.ITEM ? side : null;
        existingReasonOptions =
                scope == ReasonScope.ITEM && existingReasonOptions != null ? existingReasonOptions : List.of();
    }

    @Override
    public String toString() {
        return "ReasonSuggestionRequest[" + scope + "]";
    }

    public record ExistingReason(
            @NotNull Side side,
            @NotNull @CodePoints(min = 1, max = 100) String body) {

        @Override
        public String toString() {
            return "ExistingReason[" + side + "]";
        }
    }
}
