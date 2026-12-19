package com.swyp.vs.reward;

import java.time.Instant;
import java.util.List;

/**
 * 행동 즉시 판정하는 뱃지의 공개 통로. 조건을 충족했고 아직 없는 뱃지만 지급하며, 이번 호출로 새로 해금된 뱃지를 반환한다.
 * 같은 뱃지는 (회원, 뱃지) PK로 한 번만 저장되므로 여러 번 불러도 된다.
 */
public interface BadgeAwarder {

    /**
     * 로그인 투표 뒤 판결 뱃지를 판정한다. 투표 트랜잭션에 참여하며, 투표 이벤트를 기록한 뒤 불러야 한다.
     *
     * @param recentVoteTimes 이 회원의 최근 투표 시각, 최신순이며 이번 투표를 포함한다 (연속 판결 판정용)
     */
    List<UnlockedBadge> awardForVote(long memberId, String category, List<Instant> recentVoteTimes, Instant now);

    /** 사연 등록 뒤 판정한다. 등록 트랜잭션에 참여하며, 등록 이벤트를 기록한 뒤 불러야 한다. */
    List<UnlockedBadge> awardForPollCreated(long memberId, Instant now);

    /** 판결 링크가 회원에게 처음 연결됐을 때 판정한다. 자체 트랜잭션에서 실행한다. */
    List<UnlockedBadge> awardFirstShare(long memberId);

    /** 글쓴이 사연의 득표가 기준에 닿았는지 판정한다. 투표 트랜잭션 밖에서 부르며, 기준 이상일 때만 자체 트랜잭션을 연다. */
    void awardPopularAuthor(long authorId, long totalVotes);

    /** 마감 결과 이벤트로 관점, AI 뱃지를 판정한다. 마감 결과를 기록한 트랜잭션에 참여한다. */
    List<UnlockedBadge> awardForFinalization(long memberId, Instant now);

    /** 공유자 링크의 유입 투표 수로 공유 메신저를 판정한다. 투표 트랜잭션 밖에서 부르며, 기준 이상일 때만 자체 트랜잭션을 연다. */
    void awardShareMessenger(long sharerId);
}
