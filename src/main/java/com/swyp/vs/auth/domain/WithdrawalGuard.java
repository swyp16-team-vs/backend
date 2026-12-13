package com.swyp.vs.auth.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "withdrawal_guard")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WithdrawalGuard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "subject_digest", columnDefinition = "BINARY(32)", nullable = false)
    private byte[] subjectDigest;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public static WithdrawalGuard request(long memberId, byte[] subjectDigest, Instant now) {
        var guard = new WithdrawalGuard();
        guard.memberId = memberId;
        guard.subjectDigest = subjectDigest.clone();
        guard.requestedAt = now;
        guard.nextRetryAt = now;
        guard.expiresAt = now.plus(java.time.Duration.ofDays(30));
        return guard;
    }
}
