package com.swyp.vs.poll.exception;

import com.swyp.vs.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum PollErrorCode implements ErrorCode {
    POLL_NOT_FOUND(HttpStatus.NOT_FOUND, "사연을 찾을 수 없습니다."),
    POLL_DELETED(HttpStatus.NOT_FOUND, "삭제된 사연입니다."),
    POLL_HIDDEN(HttpStatus.NOT_FOUND, "볼 수 없는 사연입니다."),
    POLL_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘은 사연을 5건까지 올릴 수 있어요"),
    POLL_INVALID_CURSOR(HttpStatus.BAD_REQUEST, "유효하지 않은 커서입니다."),
    POLL_NOT_AUTHOR(HttpStatus.FORBIDDEN, "내 사연이 아닙니다."),
    POLL_ALREADY_CLOSED(HttpStatus.CONFLICT, "이미 마감된 사연입니다."),
    POLL_HAS_VOTES(HttpStatus.CONFLICT, "투표가 시작된 사연은 수정할 수 없습니다."),
    POLL_NOT_EDITABLE(HttpStatus.CONFLICT, "운영진이 검토 중인 사연이라 수정할 수 없습니다."),
    POLL_EDIT_CONFLICT(HttpStatus.CONFLICT, "그 사이 사연 내용이 바뀌었습니다. 최신 내용을 확인한 뒤 다시 수정해 주세요."),
    POLL_DURATION_ALREADY_PASSED(HttpStatus.BAD_REQUEST, "이미 지난 기한입니다. 다른 기한을 골라 주세요."),
    AI_VERDICT_NOT_RETRYABLE(HttpStatus.CONFLICT, "AI 판결을 다시 시도할 수 없는 상태입니다."),
    AI_VERDICT_ATTEMPTS_EXHAUSTED(HttpStatus.CONFLICT, "더 이상 다시 시도할 수 없어요"),
    AI_VERDICT_RETRY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "AI 판결을 다시 시도할 수 있는 횟수를 모두 사용했습니다");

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
