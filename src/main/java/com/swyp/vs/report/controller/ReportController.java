package com.swyp.vs.report.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.report.dto.request.CreateReportRequest;
import com.swyp.vs.report.dto.response.ReportResponse;
import com.swyp.vs.report.exception.ReportErrorCode;
import com.swyp.vs.report.service.ReportService;
import com.swyp.vs.report.service.ReportService.ReportResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공개 API. Authorization 헤더가 있으면 검증해 로그인 신고로 처리하고, 무효나 만료면 401이다.
 * 로그인 권리침해 신고의 즉시 숨김 판단에 쓰므로 비로그인으로 낮추지 않는다.
 * 같은 기기의 반복 신고를 1회로 세므로, 유효한 visitor_id 쿠키 없이 온 신고는 400으로 거절한다.
 */
@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    /** 새로 접수하면 201, 같은 기기나 같은 회원의 반복 신고면 처음 접수 결과를 200으로 돌려준다. */
    @PostMapping
    @RateLimited("report")
    public ResponseEntity<ApiResponse<ReportResponse>> report(
            @LoginUser(optional = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor,
            @Valid @RequestBody CreateReportRequest request) {
        if (!visitor.hadValidCookie()) {
            throw new BusinessException(ReportErrorCode.REPORT_VISITOR_REQUIRED);
        }
        Long memberId = member == null ? null : member.memberId();
        ReportResult result = reportService.report(
                memberId, visitor.deviceId(), request.targetType(), request.targetId(), request.reason());
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(ApiResponse.of(result.response()));
    }
}
