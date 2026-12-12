package com.swyp.vs.auth.domain;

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

@Getter
@Entity
@Table(name = "refresh_token")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "token_digest", columnDefinition = "BINARY(32)", nullable = false)
    private byte[] tokenDigest;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "rotated_at")
    private Instant rotatedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public RefreshToken(Long memberId, Long deviceId, byte[] tokenDigest, Instant createdAt, Instant expiresAt) {
        this.memberId = memberId;
        this.deviceId = deviceId;
        this.tokenDigest = tokenDigest.clone();
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    // rotate 표시
    public void markRotated(Instant now) {
        this.rotatedAt = now;
        this.revokedAt = now;
    }
}
