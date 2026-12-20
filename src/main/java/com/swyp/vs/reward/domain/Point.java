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

/** 포인트 원장 한 줄. 기존 행은 고치지 않고, 회수도 마이너스 행으로 남긴다. */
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "is_toasted", nullable = false)
    private boolean toasted;

    /** @param shown 호출한 쪽이 응답으로 적립을 이미 보여줬으면 true. 토스트 수령 대상에서 뺀다 */
    public Point(
            Long memberId, Long pollId, long sourceEventId, PointAction action, int delta, boolean shown, Instant now) {
        this.memberId = memberId;
        this.pollId = pollId;
        this.sourceEventId = sourceEventId;
        this.actionType = action.name();
        this.delta = delta;
        this.createdAt = now;
        // 회수 같은 마이너스 행은 적립 토스트로 보여주지 않는다.
        this.toasted = shown || delta <= 0;
    }
}
