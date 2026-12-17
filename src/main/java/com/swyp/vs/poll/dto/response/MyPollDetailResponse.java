package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.Visibility;
import java.time.Instant;
import java.util.List;

public record MyPollDetailResponse(
        String slug,
        String title,
        Category category,
        JudgeType judgeType,
        String optionA,
        String optionB,
        String body,
        Instant createdAt,
        Instant expiresAt,
        boolean closed,
        Visibility visibility,
        long voteCount,
        AiVerdictStatus aiVerdictStatus,
        int aiVerdictRetriesRemaining,
        boolean canEdit,
        List<Reason> reasonOptions) {

    public record Reason(Side side, String body, boolean edited) {

        static Reason from(ReasonOption option) {
            return new Reason(option.getSide(), option.getBody(), option.isEdited());
        }
    }

    public static MyPollDetailResponse from(
            Poll poll,
            boolean closed,
            long voteCount,
            AiVerdictStatus aiVerdictStatus,
            int aiVerdictRetriesRemaining,
            boolean canEdit,
            List<ReasonOption> reasonOptions) {
        return new MyPollDetailResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getJudgeType(),
                poll.getOptionA(),
                poll.getOptionB(),
                poll.getBody(),
                poll.getCreatedAt(),
                poll.getExpiresAt(),
                closed,
                poll.getVisibility(),
                voteCount,
                aiVerdictStatus,
                aiVerdictRetriesRemaining,
                canEdit,
                reasonOptions.stream().map(Reason::from).toList());
    }
}
