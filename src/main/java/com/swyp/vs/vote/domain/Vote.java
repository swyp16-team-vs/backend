package com.swyp.vs.vote.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "vote")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id")
    private Long memberId; // null 허용

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "poll_id", nullable = false)
    private Long pollId;

    @Column(name = "share_link_id")
    private Long shareLinkId; // null 허용

    @Column(name = "read_full", nullable = false)
    private boolean fullRead;

    // score 는 그대로
    // A = 10 B = 0
    @Column(name = "decision_value", nullable = false)
    private int decisionValue;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "input_mode", nullable = false, length = 16)
    private InputMode inputMode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static Vote create(
            Long memberId,
            long deviceId,
            long pollId,
            Long shareLinkId,
            boolean fullRead,
            int decisionValue,
            InputMode inputMode,
            Instant now) {

        if (decisionValue < 0 || decisionValue > 10) {
            throw new IllegalArgumentException("판결값은 0부터 10 사이여야 합니다.");
        }

        Vote vote = new Vote();
        vote.memberId = memberId;
        vote.deviceId = deviceId;
        vote.pollId = pollId;
        vote.shareLinkId = shareLinkId;
        vote.fullRead = fullRead;
        vote.decisionValue = decisionValue;
        vote.inputMode = Objects.requireNonNull(inputMode);
        vote.createdAt = Objects.requireNonNull(now);
        return vote;
    }
}
