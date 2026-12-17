package com.swyp.vs.ai.domain;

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

/** AI 호출 기록. 하루 상한은 이 기록으로 센다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiCall {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    private Long pollId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false, updatable = false)
    private AiCallType type;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    private AiCallStatus status;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 32, updatable = false)
    private byte[] inputHash;

    @JdbcTypeCode(SqlTypes.JSON)
    private String result;

    @Column(nullable = false, updatable = false)
    private Instant requestedAt;

    /** @param inputHash 전체 생성이 아니면 null */
    public static AiCall pendingReason(long memberId, byte[] inputHash, Instant now) {
        AiCall call = new AiCall();
        call.memberId = memberId;
        call.type = AiCallType.REASON;
        call.status = AiCallStatus.PENDING;
        call.inputHash = inputHash == null ? null : inputHash.clone();
        call.requestedAt = now;
        return call;
    }

    public static AiCall pendingTextCheck(long memberId, Instant now) {
        AiCall call = new AiCall();
        call.memberId = memberId;
        call.type = AiCallType.TEXT_CHECK;
        call.status = AiCallStatus.PENDING;
        call.requestedAt = now;
        return call;
    }

    public void succeed(String result) {
        this.status = AiCallStatus.READY;
        this.result = result;
    }

    public void fail() {
        this.status = AiCallStatus.FAILED;
    }
}
