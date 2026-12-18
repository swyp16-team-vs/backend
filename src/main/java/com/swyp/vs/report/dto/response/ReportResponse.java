package com.swyp.vs.report.dto.response;

import com.swyp.vs.report.domain.Report;
import com.swyp.vs.report.domain.ReportTargetType;
import java.time.Instant;

/**
 * @param targetId 사연 slug 또는 기타 의견 publicId. 내부 id는 넣지 않는다
 * @param reportedAt 반복 신고면 처음 접수한 시각
 */
public record ReportResponse(ReportTargetType targetType, String targetId, Instant reportedAt) {

    public static ReportResponse from(Report report, String publicTargetId) {
        return new ReportResponse(report.getTargetType(), publicTargetId, report.getCreatedAt());
    }
}
