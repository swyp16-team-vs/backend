package com.swyp.vs.reward;

import java.time.Instant;
import java.util.List;

/**
 * 사연, 투표 포인트의 공개 통로. 모두 호출하는 쪽의 쓰기 트랜잭션에 참여하며, 호출자가 회원 행을 잠근 뒤 불러야 한다.
 * 첫 보너스와 하루 지급 건수를 잠금 아래에서 세므로 동시 요청에도 한 번씩만 지급된다.
 */
public interface PointRewarder {

    /** 사연 등록 포인트를 적립하고 이번 적립 합계를 반환한다. */
    int rewardPollCreated(long memberId, long pollId, long sourceEventId, boolean firstBonusEligible, Instant now);

    /** 이 사연에 일반 등록 포인트를 지급했으면 같은 만큼 회수한다. 첫 사연 보너스는 유지한다. */
    void revokePollRegistration(long memberId, long pollId, long sourceEventId, Instant now);

    /** 로그인 투표의 포인트를 적립하고 이번 적립 합계를 반환한다. */
    int rewardVote(VoteFacts facts, Instant now);

    /**
     * 공유 링크 유입 투표의 글쓴이 포인트. 사연당 지급 건수가 상한보다 적을 때만 준다.
     * 같은 사연의 유입은 모두 한 글쓴이에게 가므로 글쓴이 회원 행을 잠근 뒤 부르면 상한이 지켜진다.
     */
    int rewardShareInflow(long authorId, long pollId, long sourceEventId, Instant now);

    /** 사연이 처음 기준 표에 닿았으면 글쓴이에게 적립한다. 글쓴이 회원 행을 잠근 뒤 부른다. */
    int rewardPollVotes(long authorId, long pollId, long totalVotes, Instant now);

    /**
     * @param dailyOrdinal 오늘(KST) 이 회원의 몇 번째 투표인지 (이번 투표 포함)
     * @param recentVoteTimes 이 회원의 최근 투표 시각, 최신순이며 이번 투표를 포함한다 (연속 판결 판정용)
     */
    record VoteFacts(
            long memberId,
            long pollId,
            long sourceEventId,
            boolean firstBonusEligible,
            long dailyOrdinal,
            List<Instant> recentVoteTimes,
            boolean fullRead,
            boolean reasonSelected,
            boolean otherOpinion) {

        public VoteFacts {
            recentVoteTimes = List.copyOf(recentVoteTimes);
        }
    }
}
