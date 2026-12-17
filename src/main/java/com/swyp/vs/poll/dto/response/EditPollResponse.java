package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import java.time.Instant;
import java.util.List;

/** 수정 후 사연. 이유 선택지에는 "기타"가 들어 있다. */
public record EditPollResponse(
        String slug,
        String title,
        Category category,
        JudgeType judgeType,
        String optionA,
        String optionB,
        String body,
        Instant expiresAt,
        AiVerdictStatus aiVerdictStatus,
        boolean privacyWarning,
        List<Reason> reasonOptions) {

    public record Reason(Side side, String body, boolean edited) {

        static Reason from(ReasonOption option) {
            return new Reason(option.getSide(), option.getBody(), option.isEdited());
        }
    }

    public static EditPollResponse from(
            Poll poll, AiVerdictStatus aiVerdictStatus, boolean privacyWarning, List<ReasonOption> reasonOptions) {
        return new EditPollResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getJudgeType(),
                poll.getOptionA(),
                poll.getOptionB(),
                poll.getBody(),
                poll.getExpiresAt(),
                aiVerdictStatus,
                privacyWarning,
                reasonOptions.stream().map(Reason::from).toList());
    }
}
