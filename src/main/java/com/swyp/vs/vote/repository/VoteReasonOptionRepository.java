package com.swyp.vs.vote.repository;

import com.swyp.vs.vote.domain.VoteReasonOption;
import com.swyp.vs.vote.domain.VoteReasonOptionId;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface VoteReasonOptionRepository extends JpaRepository<VoteReasonOption, VoteReasonOptionId> {

    boolean existsByIdVoteId(Long voteId);

    /**
     * 인터페이스 안에 인터페이스 넣기: 일종의 타입 처럼 사용, "인터페이스 프로젝션"
     * reasonOptionId: 별칭 , getReasonOptionId(): 결과를 읽는 메서드
     */
    interface ReasonSelectionCount {
        Long getReasonOptionId();

        long getSelectedCount();
    }

    /** 이 사연에서 이유를 하나 이상 고른 투표 수 **/
    @Query("""
            select count(distinct selection.id.voteId)
            from VoteReasonOption selection
            where selection.pollId = :pollId
            """)
    long countVotesWithReasons(@Param("pollId") long pollId);

    /** 사연의 이유 선택지별 선택 횟수**/
    @Query("""
            select selection.id.reasonOptionId as reasonOptionId,
                   count(selection) as selectedCount
            from VoteReasonOption selection
            where selection.pollId = :pollId
            group by selection.id.reasonOptionId
            """)
    List<ReasonSelectionCount> countSelectionsByReasonOption(@Param("pollId") long pollId);

    /**투표 한건에서 선택한 이유의 내부 ID 조회**/
    @Query("""
        select selection.id.reasonOptionId
        from VoteReasonOption selection
        where selection.id.voteId = :voteId
        """)
    Set<Long> findSelectedReasonOptionIds(@Param("voteId") long voteId);
}
