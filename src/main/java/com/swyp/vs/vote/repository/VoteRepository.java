package com.swyp.vs.vote.repository;

import com.swyp.vs.vote.domain.Vote;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    /** 연속 판결 판정용: 회원의 최근 투표, 최신순 */
    @Query("""
        select v.id as id, v.createdAt as createdAt from Vote v
        where v.memberId = :memberId
        order by v.createdAt desc, v.id desc
        """)
    List<RecentVote> findRecentVotes(@Param("memberId") long memberId, Limit limit);

    interface RecentVote {
        Long getId();

        Instant getCreatedAt();
    }

    /** 마감 판정용: 사연의 모든 투표 */
    List<Vote> findByPollIdOrderByIdAsc(long pollId);

    /** 익명 첫 판결 연결용: 기기의 최초 투표 (idx_vote_device_first) */
    Optional<Vote> findFirstByDeviceIdOrderByCreatedAtAscIdAsc(long deviceId);

    /** 하루 순번용: 회원의 [from, to] 투표 수 */
    long countByMemberIdAndCreatedAtBetween(long memberId, Instant from, Instant to);

    /** 익명 투표를 회원에게 연결한다. 이미 회원이 있으면 바꾸지 않는다. */
    @Modifying(flushAutomatically = true)
    @Query("update Vote v set v.memberId = :memberId where v.id = :voteId and v.memberId is null")
    int linkMember(@Param("voteId") long voteId, @Param("memberId") long memberId);

    /**해당 device 로 사연에 투표한 적 있는지**/
    boolean existsByPollIdAndDeviceId(Long pollId, Long deviceId);

    /**해당 회원이 사연에 투표한 적이 있는지**/
    boolean existsByPollIdAndMemberId(Long pollId, Long memberId);

    /**(poll_id, member_id) -> 로그인한 사람의 투표 찾기**/
    Optional<Vote> findByPollIdAndMemberId(Long pollId, Long memberId);

    /** (poll_id, device_id) & memberId IS NULL -> 비회원 투표 찾기*/
    Optional<Vote> findByPollIdAndDeviceIdAndMemberIdIsNull(Long pollId, Long deviceId);
}
