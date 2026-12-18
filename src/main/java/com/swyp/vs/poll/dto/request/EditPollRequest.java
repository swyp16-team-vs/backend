package com.swyp.vs.poll.dto.request;

import com.swyp.vs.common.validation.CodePoints;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.PollEdit;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 보낸 항목만 수정한다. 최소 한 항목은 있어야 한다. 본문이 로그에 남지 않도록 toString을 가린다.
 *
 * @param reasonOptions 내용(제목, 판결 방식, 선택지, 설명)이 바뀌면 필수. 보내면 전체 목록으로 교체한다
 */
public record EditPollRequest(
        @Pattern(regexp = NOT_BLANK, message = "공백만으로 보낼 수 없습니다.") @CodePoints(min = 2, max = 100)
        String title,

        Category category,
        JudgeType judgeType,
        PollDuration duration,

        @Pattern(regexp = NOT_BLANK, message = "공백만으로 보낼 수 없습니다.") @CodePoints(min = 1, max = 100)
        String optionA,

        @Pattern(regexp = NOT_BLANK, message = "공백만으로 보낼 수 없습니다.") @CodePoints(min = 1, max = 100)
        String optionB,

        @CodePoints(max = 3000) String body,
        @Size(max = 6) List<@NotNull @Valid ReasonOptionInput> reasonOptions) {

    /** 공백이 아닌 글자가 하나 이상 있다. null은 통과한다. */
    private static final String NOT_BLANK = "(?s).*\\S.*";

    public EditPollRequest {
        reasonOptions = ReasonOptionInput.withoutOther(reasonOptions);
    }

    public PollEdit toEdit() {
        return new PollEdit(title, category, judgeType, optionA, optionB, body, duration);
    }

    @AssertTrue(message = "수정할 항목을 하나 이상 보내 주세요.")
    public boolean isAnyFieldPresent() {
        return title != null
                || category != null
                || judgeType != null
                || duration != null
                || optionA != null
                || optionB != null
                || body != null
                || reasonOptions != null;
    }

    @Override
    public String toString() {
        return "EditPollRequest[]";
    }
}
