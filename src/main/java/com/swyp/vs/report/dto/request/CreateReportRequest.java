package com.swyp.vs.report.dto.request;

import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportTargetType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param targetId POLL이면 사연 slug, OPINION이면 기타 의견 publicId */
public record CreateReportRequest(
        @NotNull ReportTargetType targetType,
        @NotBlank @Size(max = 96) String targetId,
        @NotNull ReportReason reason) {}
