package com.swyp.vs.ai.dto.request;

import com.swyp.vs.ai.domain.Category;
import com.swyp.vs.ai.domain.JudgeType;
import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.common.validation.CodePoints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 본문이 로그에 남지 않도록 toString을 가린다.
 *
 * @param title 전체 생성에서 비우면 제목도 함께 만든다. 있으면 이유만 만든다. 항목 하나를 다시 만들 때는 필수
 * @param category 생략할 수 있다
 */
@ValidReasonScope
public record ReasonSuggestionRequest(
        @CodePoints(min = 2, max = 100) String title,
        Category category,
        @NotNull JudgeType judgeType,
        @NotNull @CodePoints(min = 1, max = 100) String optionA,
        @NotNull @CodePoints(min = 1, max = 100) String optionB,
        @CodePoints(max = 3000) String body,
        ReasonScope scope,
        Side side,
        List<@Valid ExistingReason> existingReasonOptions) {

    public ReasonSuggestionRequest {
        title = title == null || title.isBlank() ? null : title;
        body = body == null ? "" : body;
        scope = scope == null ? ReasonScope.ALL : scope;
        // 전체 생성에는 쓰지 않는 값이다.
        side = scope == ReasonScope.ITEM ? side : null;
        existingReasonOptions =
                scope == ReasonScope.ITEM && existingReasonOptions != null ? existingReasonOptions : List.of();
    }

    /** 제목이 아직 없는 첫 생성이면 제목도 만든다. 글쓴이가 정한 제목은 덮어쓰지 않는다. */
    public boolean needsTitle() {
        return scope == ReasonScope.ALL && title == null;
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
