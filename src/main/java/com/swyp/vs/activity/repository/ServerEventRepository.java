package com.swyp.vs.activity.repository;

import com.swyp.vs.activity.domain.ServerEvent;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    boolean existsByIdempotencyKey(String idempotencyKey);

    /** 다시 패스해도 트랜잭션을 깨지 않도록 멱등 키 중복은 무시한다. */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO server_event (member_id, device_id, poll_id, event_type, idempotency_key, category, occurred_at)
            VALUES (:memberId, :deviceId, :pollId, 'PASS', :idempotencyKey, :category, :occurredAt)
            ON DUPLICATE KEY UPDATE id = id
            """)
    void insertPassIfAbsent(
            @Param("memberId") Long memberId,
            @Param("deviceId") long deviceId,
            @Param("pollId") long pollId,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("category") String category,
            @Param("occurredAt") Instant occurredAt);

    @Query("""
            select e.voteId from ServerEvent e
            where e.memberId = :memberId and e.eventType = :eventType
            """)
    Optional<Long> findVoteIdByMemberIdAndEventType(
            @Param("memberId") long memberId, @Param("eventType") String eventType);

    @Modifying(flushAutomatically = true)
    @Query("""
            update ServerEvent e set e.memberId = :memberId
            where e.voteId = :voteId and e.memberId is null and e.eventType in :eventTypes
            """)
    int assignMember(
            @Param("voteId") long voteId,
            @Param("memberId") long memberId,
            @Param("eventTypes") Collection<String> eventTypes);

    @Query(nativeQuery = true, value = """
            SELECT COALESCE(SUM(e.event_type = 'FINALIZED_MAJORITY'), 0) AS majority,
                   COALESCE(SUM(e.event_type = 'FINALIZED_MINORITY'), 0) AS minority,
                   COALESCE(SUM(e.event_type = 'FINALIZED_TIE'), 0) AS tie,
                   COALESCE(SUM(e.event_type = 'FINALIZED_AI_AGREE'), 0) AS aiAgree,
                   COALESCE(SUM(e.event_type = 'FINALIZED_AI_DISAGREE'), 0) AS aiDisagree
            FROM server_event e
            WHERE e.member_id = :memberId
              AND e.event_type IN ('FINALIZED_MAJORITY', 'FINALIZED_MINORITY', 'FINALIZED_TIE', 'FINALIZED_AI_AGREE', 'FINALIZED_AI_DISAGREE')
            """)
    OutcomeStatsRow outcomeStats(@Param("memberId") long memberId);

    interface OutcomeStatsRow {

        long getMajority();

        long getMinority();

        long getTie();

        long getAiAgree();

        long getAiDisagree();
    }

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
