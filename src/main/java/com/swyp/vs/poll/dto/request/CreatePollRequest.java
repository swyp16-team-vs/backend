package com.swyp.vs.poll.dto.request;

import com.swyp.vs.common.validation.CodePoints;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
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
        reasonOptions = ReasonOptionInput.withoutOther(reasonOptions);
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

        /** "기타"는 서버가 붙이므로 같은 문구로 온 항목은 버린다. 수정 화면이 기존 목록을 그대로 돌려보내도 중복되지 않는다. */
        static List<ReasonOptionInput> withoutOther(List<ReasonOptionInput> inputs) {
            if (inputs == null) {
                return null;
            }
            return inputs.stream()
                    .filter(input -> input == null
                            || input.body() == null
                            || !ReasonOption.OTHER_BODY.equals(input.body().strip()))
                    .toList();
        }

        @Override
        public String toString() {
            return "ReasonOptionInput[" + side + "]";
        }
    }
}
