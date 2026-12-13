package com.swyp.vs.poll.exception;

import com.swyp.vs.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum PollErrorCode implements ErrorCode {
    POLL_NOT_FOUND(HttpStatus.NOT_FOUND, "사연을 찾을 수 없습니다."),
    POLL_DELETED(HttpStatus.NOT_FOUND, "삭제된 사연입니다."),
    POLL_HIDDEN(HttpStatus.NOT_FOUND, "볼 수 없는 사연입니다."),
    POLL_INVALID_CURSOR(HttpStatus.BAD_REQUEST, "유효하지 않은 커서입니다.");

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
