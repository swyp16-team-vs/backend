package com.swyp.vs.moderation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 운영자가 판단해야 하는 대상. decidedAt이 비어 있으면 대기 중이다. 사유는 알림에만 쓰고 저장하지 않는다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Review {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 7, nullable = false, updatable = false)
    private ReviewTargetType targetType;

    @Column(nullable = false, updatable = false)
    private Long targetId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** 운영자 조치 API에서 기록한다. 그 전까지는 읽기만 한다. */
    @Column(insertable = false, updatable = false)
    private Instant decidedAt;

    public static Review queue(ReviewTargetType targetType, long targetId, Instant now) {
        Review review = new Review();
        review.targetType = targetType;
        review.targetId = targetId;
        review.createdAt = now;
        return review;
    }
}
