package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.ViewerState;
import java.time.Instant;
import java.util.List;

public record PollDetailResponse(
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
        long voteCount,
        ViewerState viewerState,
        List<Reason> reasonOptions) {

    public record Reason(String publicId, Side side, String body) {

        static Reason from(ReasonOption option) {
            return new Reason(option.getPublicId(), option.getSide(), option.getBody());
        }
    }

    public static PollDetailResponse from(
            Poll poll, long voteCount, ViewerState viewerState, boolean closed, List<ReasonOption> reasonOptions) {
        return new PollDetailResponse(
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
                voteCount,
                viewerState,
                reasonOptions.stream().map(Reason::from).toList());
    }
}
