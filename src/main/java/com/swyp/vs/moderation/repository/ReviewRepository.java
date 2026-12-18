package com.swyp.vs.moderation.repository;

import com.swyp.vs.moderation.domain.Review;
import com.swyp.vs.moderation.domain.ReviewTargetType;
import java.time.Instant;
import java.util.Optional;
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
}
