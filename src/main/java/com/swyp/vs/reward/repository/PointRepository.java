package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Point;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PointRepository extends Repository<Point, Long> {

    Point save(Point point);

    @Query(value = """
                    SELECT COALESCE(SUM(delta), 0)
                    FROM point
                    WHERE member_id = :memberId
                    """, nativeQuery = true)
    Integer sumDeltaByMemberId(@Param("memberId") long memberId);

    boolean existsByMemberIdAndActionType(long memberId, String actionType);

    long countByPollIdAndActionType(long pollId, String actionType);

    long countByMemberIdAndActionTypeAndCreatedAtGreaterThanEqual(long memberId, String actionType, Instant from);

    /** 이 사연에 지급한 등록 포인트. 회수는 설정값이 아니라 실제 지급액으로 한다. */
    @Query("select p.delta from Point p where p.pollId = :pollId and p.actionType = :actionType")
    Optional<Integer> findDeltaByPollIdAndActionType(
            @Param("pollId") long pollId, @Param("actionType") String actionType);
}
