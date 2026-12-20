package com.swyp.vs.common.exception;

import java.util.List;
import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ValidationError> errors;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    /** 어느 필드가 문제인지 함께 알린다. 값 자체는 담지 않는다. */
    public BusinessException(ErrorCode errorCode, List<ValidationError> errors) {
        super(errorCode.message());
        this.errorCode = errorCode;
        this.errors = List.copyOf(errors);
    }

    /** DB 오류 등 원인을 남겨 장애를 추적할 수 있게 한다. */
    public BusinessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.message(), cause);
        this.errorCode = errorCode;
        this.errors = List.of();
    }
}
