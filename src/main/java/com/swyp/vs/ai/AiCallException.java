package com.swyp.vs.ai;

/** 외부 AI 호출 실패. 요청과 응답 본문이 섞이지 않도록 원인 예외를 담지 않는다. */
public class AiCallException extends RuntimeException {

    private final boolean retryable;

    public AiCallException(String reason, boolean retryable) {
        super(reason);
        this.retryable = retryable;
    }

    /** 타임아웃, 429(한도 소진 제외), 5xx면 true */
    public boolean isRetryable() {
        return retryable;
    }
}
