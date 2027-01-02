package com.swyp.vs.moderation.repository;

import com.swyp.vs.moderation.domain.Review;
import com.swyp.vs.moderation.domain.ReviewTargetType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByTargetTypeAndTargetIdAndDecidedAtIsNull(ReviewTargetType targetType, Long targetId);

    @Query("""
            select max(r.decidedAt)
            from Review r
            where r.targetType = :targetType
              and r.targetId = :targetId
            """)
    Optional<Instant> findLastDecidedAt(ReviewTargetType targetType, Long targetId);

    /** 파기 대상. 결정 전 검토는 decidedAt이 null이라 포함되지 않는다. */
    @Query("select r.id from Review r where r.decidedAt <= :cutoff order by r.id")
    List<Long> findIdsDecidedUntil(Instant cutoff, Limit limit);
}
