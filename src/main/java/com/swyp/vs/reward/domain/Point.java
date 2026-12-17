package com.swyp.vs.reward.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;

@Getter
@Entity
@Table(name = "point")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Point {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "poll_id")
    private Long pollId;

    @Column(name = "source_event_id", nullable = false)
    private Long sourceEventId;

    @Column(name = "action_type", length = 40, nullable = false)
    private String actionType;

    @Column(name = "delta", nullable = false)
    private int delta;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Point(Long memberId, Long pollId, Long sourceEventId, String actionType, int delta) {
        this.memberId = memberId;
        this.pollId = pollId;
        this.sourceEventId = sourceEventId;
        this.actionType = actionType;
        this.delta = delta;
        this.createdAt = Instant.now();
    }
}
