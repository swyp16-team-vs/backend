package com.swyp.vs.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

public enum CommonErrorCode implements ErrorCode {
    COMMON_VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    COMMON_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다."),
    COMMON_METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    COMMON_BAD_REQUEST(HttpStatus.BAD_REQUEST, "처리할 수 없는 요청입니다."),
    COMMON_REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "같은 요청을 처리하고 있어요. 잠시 후 다시 시도해 주세요."),
    COMMON_IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_ENTITY, "이미 사용한 요청 키예요. 새 키로 다시 시도해 주세요."),
    COMMON_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많아요. 잠시 후 다시 시도해 주세요."),
    COMMON_INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;

    CommonErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    /** Spring이 처리하는 예외(검증, 404, 405 등)에 붙일 코드. */
    static CommonErrorCode from(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> COMMON_VALIDATION_FAILED;
            case 404 -> COMMON_NOT_FOUND;
            case 405 -> COMMON_METHOD_NOT_ALLOWED;
            default -> status.is4xxClientError() ? COMMON_BAD_REQUEST : COMMON_INTERNAL_ERROR;
        };
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String message() {
        return message;
    }
}
