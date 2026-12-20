package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.MemberBadge;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MemberBadgeRepository extends Repository<MemberBadge, MemberBadge.Id> {

    boolean existsById(MemberBadge.Id id);

    List<MemberBadge> findByIdMemberId(long memberId);

    /**
     * 이미 있으면 0을 반환한다. 동시 요청이 와도 PK로 한 요청만 1을 받는다.
     * JPA save는 중복 시 예외로 트랜잭션을 롤백 전용으로 만들어, 함께 묶인 투표나 사연 등록까지 실패시키므로 쓰지 않는다.
     */
    @Modifying
    @Query(value = """
            INSERT IGNORE INTO member_badge (member_id, badge_id, earned_at, is_toasted, is_seen)
            VALUES (:memberId, :badgeId, :now, FALSE, FALSE)
            """, nativeQuery = true)
    int insertIgnore(@Param("memberId") long memberId, @Param("badgeId") long badgeId, @Param("now") Instant now);

    /**
     * 동시 수령 요청이 같은 행을 함께 읽지 않도록 잠근다. 잠금 읽기는 최신 커밋을 보므로, 먼저 잠근 요청이 커밋하면 뒤 요청은 수령된 행을 건너뛴다.
     */
    @Query(value = """
            SELECT badge_id FROM member_badge
            WHERE member_id = :memberId AND is_toasted = FALSE
            ORDER BY earned_at, badge_id
            FOR UPDATE
            """, nativeQuery = true)
    List<Long> lockUntoastedBadgeIds(@Param("memberId") long memberId);

    @Modifying
    @Query(value = """
            UPDATE member_badge SET is_toasted = TRUE
            WHERE member_id = :memberId AND badge_id IN (:badgeIds)
            """, nativeQuery = true)
    int markToasted(@Param("memberId") long memberId, @Param("badgeIds") Collection<Long> badgeIds);

    @Modifying
    @Query(value = """
            UPDATE member_badge SET is_seen = TRUE
            WHERE member_id = :memberId AND is_seen = FALSE
            """, nativeQuery = true)
    int markAllSeen(@Param("memberId") long memberId);
}
