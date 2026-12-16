package com.swyp.vs.poll.dto.request;

import com.swyp.vs.common.validation.CodePoints;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.Side;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 본문이 로그에 남지 않도록 toString을 가린다. */
public record CreatePollRequest(
        @NotBlank @CodePoints(min = 2, max = 100) String title,
        @NotNull Category category,
        @NotNull JudgeType judgeType,
        @NotNull PollDuration duration,
        @NotBlank @CodePoints(min = 1, max = 100) String optionA,
        @NotBlank @CodePoints(min = 1, max = 100) String optionB,
        @CodePoints(max = 3000) String body,
        @NotNull @Size(max = 6) List<@NotNull @Valid ReasonOptionInput> reasonOptions) {

    public CreatePollRequest {
        body = body == null ? "" : body;
    }

    @Override
    public String toString() {
        return "CreatePollRequest[]";
    }

    /** @param edited 생략하면 false. AI가 만든 문구를 글쓴이가 고쳤거나 직접 썼으면 true */
    public record ReasonOptionInput(
            @NotNull Side side,
            @NotBlank @CodePoints(min = 1, max = 100) String body,
            Boolean edited) {

        public ReasonOptionInput {
            edited = edited != null && edited;
        }

        @Override
        public String toString() {
            return "ReasonOptionInput[" + side + "]";
        }
    }
}
