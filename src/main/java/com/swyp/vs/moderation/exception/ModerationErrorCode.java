package com.swyp.vs.moderation.exception;

import com.swyp.vs.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum ModerationErrorCode implements ErrorCode {
    MODERATION_PROFANITY_DETECTED(HttpStatus.BAD_REQUEST, "욕설이나 혐오 표현이 들어 있어요. 고쳐서 다시 올려 주세요"),
    MODERATION_MEANINGLESS_CONTENT(HttpStatus.BAD_REQUEST, "의미를 알 수 없는 내용이에요. 고민을 구체적으로 적어 주세요");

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
