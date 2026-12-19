package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.JudgmentRatio;
import com.swyp.vs.poll.VoteTally;

/** aCount와 bCount는 카드에 표시할 10점 기준 판결 비율이다. */
public record PollCardResult(long aCount, long bCount) {

    public static PollCardResult from(VoteTally tally) {
        if (tally.total() == 0) return null;

        JudgmentRatio ratio = JudgmentRatio.from(tally.scoreSum(), tally.total());
        return new PollCardResult(ratio.a(), ratio.b());
    }
}
