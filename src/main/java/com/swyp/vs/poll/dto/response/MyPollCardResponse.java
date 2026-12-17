package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.Visibility;
import java.time.Instant;

/** 본인 사연이므로 진행 중에도 결과를 내려준다. */
public record MyPollCardResponse(
        String slug,
        String title,
        Category category,
        JudgeType judgeType,
        long voteCount,
        Result result,
        Instant expiresAt,
        boolean closed,
        Visibility visibility) {

    public record Result(long aCount, long bCount) {}

    public static MyPollCardResponse from(Poll poll, VoteTally tally, boolean closed) {
        return new MyPollCardResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getJudgeType(),
                tally.total(),
                new Result(tally.aCount(), tally.bCount()),
                poll.getExpiresAt(),
                closed,
                poll.getVisibility());
    }
}
