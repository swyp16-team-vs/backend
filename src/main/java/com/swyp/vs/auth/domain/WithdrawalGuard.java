package com.swyp.vs.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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
    @Column(name = "subject_digest", columnDefinition = "BINARY(32)", nullable = false)
    private byte[] subjectDigest;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
