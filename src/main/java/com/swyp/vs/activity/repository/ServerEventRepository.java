package com.swyp.vs.activity.repository;

import com.swyp.vs.activity.domain.ServerEvent;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServerEventRepository extends JpaRepository<ServerEvent, Long> {

    Optional<ServerEvent> findByIdempotencyKey(String idempotencyKey);

    long countByMemberIdAndEventType(Long memberId, String eventType);

    /** KST에는 서머타임이 없어 UTC에 9시간을 더해 시각을 구한다. MySQL 타임존 테이블에 의존하지 않기 위해서다. */
    @Query(nativeQuery = true, value = """
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(e.read_full), 0) AS fullRead,
                   COALESCE(SUM(e.reason_selected), 0) AS reasonSelected,
                   COALESCE(SUM(e.other_opinion), 0) AS otherOpinion,
                   COALESCE(SUM(e.category = :category), 0) AS sameCategory,
                   COUNT(DISTINCT e.category) AS categories,
                   COALESCE(SUM(HOUR(e.occurred_at + INTERVAL 9 HOUR) < :dawnEndHour), 0) AS dawn
            FROM server_event e
            WHERE e.member_id = :memberId AND e.event_type = :eventType
            """)
    VoteStatsRow voteStats(
            @Param("memberId") long memberId,
            @Param("eventType") String eventType,
            @Param("category") String category,
            @Param("dawnEndHour") int dawnEndHour);

    interface VoteStatsRow {

        long getTotal();

        long getFullRead();

        long getReasonSelected();

        long getOtherOpinion();

        long getSameCategory();

        long getCategories();

        long getDawn();
    }
}
