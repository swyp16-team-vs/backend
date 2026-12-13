package com.swyp.vs.poll.domain;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;

final class TextLength {

    private TextLength() {}

    /** 글자 수는 코드 포인트로 센다. DB의 utf8mb4 길이와 같은 기준이다. */
    static String require(String value, int min, int max) {
        int length = value.codePointCount(0, value.length());
        if (length < min || length > max) {
            throw new BusinessException(CommonErrorCode.COMMON_VALIDATION_FAILED);
        }
        return value;
    }
}
