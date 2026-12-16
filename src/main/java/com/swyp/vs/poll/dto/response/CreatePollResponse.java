package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import java.time.Instant;

/** 사연 id는 넣지 않는다. 보상(F-18)은 아직 연결하지 않아 reward는 항상 null이다. */
public record CreatePollResponse(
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
        Object reward) {

    public static CreatePollResponse from(Poll poll, AiVerdictStatus aiVerdictStatus, boolean privacyWarning) {
        return new CreatePollResponse(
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
                null);
    }
}
