package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Point;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * 동시 수령 요청이 같은 행을 함께 읽지 않도록 잠근다. 잠금 읽기는 최신 커밋을 보므로, 먼저 잠근 요청이 커밋하면 뒤 요청은 수령된 행을 건너뛴다.
     */
    @Query(value = """
            SELECT id, source_event_id AS sourceEventId, action_type AS actionType, delta
            FROM point
            WHERE member_id = :memberId AND is_toasted = FALSE
            ORDER BY id
            FOR UPDATE
            """, nativeQuery = true)
    List<UntoastedPoint> lockUntoasted(@Param("memberId") long memberId);

    @Modifying
    @Query(value = """
            UPDATE point SET is_toasted = TRUE
            WHERE member_id = :memberId AND id IN (:ids)
            """, nativeQuery = true)
    int markToasted(@Param("memberId") long memberId, @Param("ids") Collection<Long> ids);

    interface UntoastedPoint {
        long getId();

        long getSourceEventId();

        String getActionType();

        int getDelta();
    }

    /** 이 사연에 지급한 등록 포인트. 회수는 설정값이 아니라 실제 지급액으로 한다. */
    @Query("select p.delta from Point p where p.pollId = :pollId and p.actionType = :actionType")
    Optional<Integer> findDeltaByPollIdAndActionType(
            @Param("pollId") long pollId, @Param("actionType") String actionType);
}
