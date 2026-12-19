package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Point;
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
}
