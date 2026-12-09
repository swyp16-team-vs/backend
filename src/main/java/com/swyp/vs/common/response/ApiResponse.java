package com.swyp.vs.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 성공 응답. 실패 응답은 ProblemDetail을 사용한다. */
public record ApiResponse<T>(
        T data, @JsonInclude(JsonInclude.Include.NON_NULL) Object meta) {

    public static <T> ApiResponse<T> of(T data) {
        return new ApiResponse<>(data, null);
    }

    public static <T> ApiResponse<T> of(T data, Object meta) {
        return new ApiResponse<>(data, meta);
    }
}
