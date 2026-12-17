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

    /**
     * 사연 내용이 바뀌어 판결을 새 revision으로 다시 만든다. 이전 판결은 숨긴다.
     * 수정 후 재생성도 전체 시도에 세며 횟수를 초기화하지 않는다. 진행 중이던 이전 시도의 결과는
     * 시도 번호가 달라져 저장되지 않는다.
     *
     * @return 새 시도를 시작했으면 true. 전체 시도를 이미 다 썼으면 FAILED와 재시도 제외로 두고 false.
     */
    public boolean restartForEdit(int newPollRevision, Instant now) {
        pollRevision = newPollRevision;
        decisionValue = null;
        body = null;
        model = null;
        promptVersion = null;
        generatedAt = null;
        manualAttempt = false;
        requestedAt = now;
        if (attemptCount >= ATTEMPT_LIMIT) {
            status = AiVerdictStatus.FAILED;
            retryExcluded = true;
            return false;
        }
        status = AiVerdictStatus.PENDING;
        attemptCount++;
        return true;
    }

    /** 수동 상한과 전체 시도 상한 중 먼저 닿는 쪽 기준의 남은 수동 재시도 횟수 */
    public int remainingRetries() {
        return Math.max(0, Math.min(MANUAL_RETRY_LIMIT - manualRetryCount, ATTEMPT_LIMIT - attemptCount));
    }
}
