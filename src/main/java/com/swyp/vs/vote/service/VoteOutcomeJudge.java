package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog.OutcomeRecord;
import com.swyp.vs.activity.ServerEventLog.VoteOutcome;
import com.swyp.vs.vote.domain.Vote;
import java.util.ArrayList;
import java.util.List;

/**
 * 마감 결과 판정. 6~10은 A, 0~4는 B, 5는 중립이며 다수, 소수, 팽팽은 A/B 표 수로 정한다(F-07).
 * 중립 표와 중립 AI는 어느 쪽에도 세지 않고, A, B가 모두 0표면 사람 판정을 하지 않는다.
 */
final class VoteOutcomeJudge {

    private static final int NEUTRAL = 5;

    private VoteOutcomeJudge() {}

    /** @param aiDecisionValue READY인 AI 판결이 없으면 null */
    static List<OutcomeRecord> judge(List<Vote> votes, Integer aiDecisionValue) {
        long a =
                votes.stream().filter(vote -> side(vote.getDecisionValue()) > 0).count();
        long b =
                votes.stream().filter(vote -> side(vote.getDecisionValue()) < 0).count();
        int majority = Long.compare(a, b);
        boolean humanJudged = a + b > 0;
        int aiSide = aiDecisionValue == null ? 0 : side(aiDecisionValue);

        List<OutcomeRecord> outcomes = new ArrayList<>();
        for (Vote vote : votes) {
            int mine = side(vote.getDecisionValue());
            if (humanJudged && majority == 0) {
                // 팽팽(균형 감각)은 내 판결값과 무관하게 센다.
                outcomes.add(record(vote, VoteOutcome.TIE));
            } else if (humanJudged && mine != 0) {
                outcomes.add(record(vote, mine == majority ? VoteOutcome.MAJORITY : VoteOutcome.MINORITY));
            }
            if (aiSide != 0 && mine != 0) {
                outcomes.add(record(vote, mine == aiSide ? VoteOutcome.AI_AGREE : VoteOutcome.AI_DISAGREE));
            }
        }
        return outcomes;
    }

    /** A면 1, B면 -1, 중립이면 0 */
    private static int side(int decisionValue) {
        return Integer.compare(decisionValue, NEUTRAL);
    }

    private static OutcomeRecord record(Vote vote, VoteOutcome outcome) {
        return new OutcomeRecord(vote.getId(), vote.getMemberId(), vote.getDeviceId(), outcome);
    }
}
