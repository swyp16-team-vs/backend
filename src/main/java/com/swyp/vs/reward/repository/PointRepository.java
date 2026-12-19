package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Point;
import java.time.Instant;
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

    long countByMemberIdAndActionTypeAndCreatedAtGreaterThanEqual(long memberId, String actionType, Instant from);

    boolean existsByPollIdAndActionType(long pollId, String actionType);
}
