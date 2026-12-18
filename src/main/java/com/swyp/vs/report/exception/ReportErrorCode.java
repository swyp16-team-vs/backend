package com.swyp.vs.report.exception;

import com.swyp.vs.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum ReportErrorCode implements ErrorCode {
    REPORT_VISITOR_REQUIRED(HttpStatus.BAD_REQUEST, "기기 식별 쿠키가 필요해요."),
    REPORT_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "신고할 수 없는 대상입니다");

    private final HttpStatus status;
    private final String message;

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String message() {
        return message;
    }
}
