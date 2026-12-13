package com.swyp.vs.member.exception;

import com.swyp.vs.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum MemberErrorCode implements ErrorCode {
    MEMBER_NICKNAME_CANDIDATES_EXHAUSTED(HttpStatus.CONFLICT, "지금 뽑을 수 있는 닉네임이 없어요."),

    MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "닉네임 후보 발급 중 오류가 발생했어요. 잠시 후 다시 시도해 주세요."),

    MEMBER_NICKNAME_CONFIRMATION_INVALID(HttpStatus.BAD_REQUEST, "사용할 수 없는 닉네임이에요."),

    MEMBER_NICKNAME_ALREADY_IN_USE(HttpStatus.CONFLICT, "이미 사용 중인 닉네임이에요."),

    MEMBER_NICKNAME_CONFIRMATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "닉네임 변경 중 오류가 발생했어요. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    MemberErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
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
