package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ViewerState;
import java.time.Instant;

public record PollCardResponse(
        String slug,
        String title,
        Category category,
        JudgeType judgeType,
        long voteCount,
        Instant expiresAt,
        boolean closed,
        ViewerState viewerState,
        Result result) {

    public record Result(long aCount, long bCount) {}

    /** 투표 전에는 결과를 공개하지 않는다. */
    public static PollCardResponse from(Poll poll, VoteTally tally, ViewerState viewerState, boolean closed) {
        boolean hidden = viewerState == ViewerState.VOTABLE;
        return new PollCardResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getJudgeType(),
                tally.total(),
                poll.getExpiresAt(),
                closed,
                viewerState,
                hidden ? null : new Result(tally.aCount(), tally.bCount()));
    }
}
