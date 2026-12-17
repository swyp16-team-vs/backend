package com.swyp.vs.report.domain;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ValidationError;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 신고 한 건. 같은 대상에 같은 기기, 같은 회원은 한 건만 남는다 (UNIQUE). 수정하지 않는다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long deviceId;

    @Column(updatable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 7, nullable = false, updatable = false)
    private ReportTargetType targetType;

    @Column(nullable = false, updatable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 48, nullable = false, updatable = false)
    private ReportReason reason;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** @param memberId 로그인 신고면 회원 id, 아니면 null */
    public static Report create(
            long deviceId,
            Long memberId,
            ReportTargetType targetType,
            long targetId,
            ReportReason reason,
            Instant now) {
        requireAllowed(targetType, reason);
        Report report = new Report();
        report.deviceId = deviceId;
        report.memberId = memberId;
        report.targetType = targetType;
        report.targetId = targetId;
        report.reason = reason;
        // DATETIME(6)에 저장되는 값과 같게 맞춰 새 접수와 반복 신고의 접수 시각이 같게 보이도록 한다.
        report.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        return report;
    }

    /** 대상 유형에서 고를 수 없는 사유면 400으로 거절한다. */
    public static void requireAllowed(ReportTargetType targetType, ReportReason reason) {
        if (!reason.allows(targetType)) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reason", "신고 대상에 맞지 않는 사유예요")));
        }
    }

    /** 로그인 사용자가 권리침해로 신고하면 건수와 관계없이 바로 숨긴다. */
    public boolean hidesImmediately() {
        return memberId != null && reason == ReportReason.RIGHTS_VIOLATION;
    }
}
