package com.swyp.vs.vote.repository;

import com.swyp.vs.vote.domain.Vote;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VoteRepository extends JpaRepository<Vote, Long> {

    /**
     * 한 판결값에 몇 표가 저장되었는가를 나타낸다.
     * ex) 정도현 사연에 5점, 7점, 7점이 저장되었다면
     * 조회 결과는 5점 -> 1표 // 7점 -> 2표 로 집계된다.
     */
    interface DecisionCount {
        int getDecisionValue();

        long getVoteCount();
    }

    @Query("""
        select v.decisionValue as decisionValue,
               count(v) as voteCount
        from Vote v
        where v.pollId = :pollId
        group by v.decisionValue
        order by v.decisionValue
        """)
    List<DecisionCount> countVotesByDecisionValue(@Param("pollId") long pollId);

    long countByCreatedAtBetween(Instant start, Instant end);

    /** 포인트 순번용: 회원의 오늘(KST) 투표 수 */
    long countByMemberIdAndCreatedAtGreaterThanEqual(long memberId, Instant from);

    /** 연속 판결 판정용: 회원의 최근 투표 시각, 최신순 */
    @Query("""
        select v.createdAt from Vote v
        where v.memberId = :memberId
        order by v.createdAt desc, v.id desc
        """)
    List<Instant> findRecentCreatedAt(@Param("memberId") long memberId, Limit limit);

    /**해당 device 로 사연에 투표한 적 있는지**/
    boolean existsByPollIdAndDeviceId(Long pollId, Long deviceId);

    /**해당 회원이 사연에 투표한 적이 있는지**/
    boolean existsByPollIdAndMemberId(Long pollId, Long memberId);

    /**(poll_id, member_id) -> 로그인한 사람의 투표 찾기**/
    Optional<Vote> findByPollIdAndMemberId(Long pollId, Long memberId);

    /** (poll_id, device_id) & memberId IS NULL -> 비회원 투표 찾기*/
    Optional<Vote> findByPollIdAndDeviceIdAndMemberIdIsNull(Long pollId, Long deviceId);
}
