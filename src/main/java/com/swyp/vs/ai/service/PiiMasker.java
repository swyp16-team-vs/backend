package com.swyp.vs.ai.service;

import com.swyp.vs.common.privacy.PiiPatterns;

/** 외부로 보내기 전에 개인 식별 형식을 가린다. */
final class PiiMasker {

    private PiiMasker() {}

    static String mask(String text) {
        return PiiPatterns.mask(text);
    }
}
