package com.swyp.vs.poll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 사연당 한 건이며 PK가 poll_id다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiVerdict {

    @Id
    private Long pollId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poll_id")
    private Poll poll;

    @Column(nullable = false)
    private int pollRevision;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    private AiVerdictStatus status;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(nullable = false)
    private int attemptCount;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(nullable = false)
    private int manualRetryCount;

    @Column(nullable = false)
    private boolean retryExcluded;

    @Column(nullable = false)
    private boolean manualAttempt;

    @Column(nullable = false)
    private Instant requestedAt;

    private Integer decisionValue;

    @Column(columnDefinition = "TEXT")
    private String body;

    @Column(length = 64)
    private String model;

    @Column(length = 32)
    private String promptVersion;

    private Instant generatedAt;

    public static final int MANUAL_RETRY_LIMIT = 3;
    public static final int ATTEMPT_LIMIT = 5;

    public static AiVerdict pending(Poll poll, Instant now) {
        AiVerdict verdict = new AiVerdict();
        verdict.poll = poll;
        verdict.pollRevision = poll.getRevision();
        verdict.status = AiVerdictStatus.PENDING;
        verdict.attemptCount = 1;
        verdict.requestedAt = now;
        return verdict;
    }

    /** FAILED 판결을 수동 시도로 다시 시작한다. 호출하기 전에 횟수 상한을 확인한다. */
    public void startManualRetry(Instant now) {
        status = AiVerdictStatus.PENDING;
        manualRetryCount++;
        attemptCount++;
        manualAttempt = true;
        requestedAt = now;
    }

    /** 수동 상한과 전체 시도 상한 중 먼저 닿는 쪽 기준의 남은 수동 재시도 횟수 */
    public int remainingRetries() {
        return Math.max(0, Math.min(MANUAL_RETRY_LIMIT - manualRetryCount, ATTEMPT_LIMIT - attemptCount));
    }
}
