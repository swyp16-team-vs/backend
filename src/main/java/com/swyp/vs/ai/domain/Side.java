package com.swyp.vs.ai.domain;

/** 이유가 지지하는 쪽. COMMON은 쪽이 없는 이유로, 정도형에서 A, B 구분이 생기기 전에 등록된 이유에만 쓴다. */
public enum Side {
    A,
    B,
    COMMON;

    public boolean matches(JudgeType judgeType) {
        return this != COMMON || judgeType == JudgeType.SCALE;
    }
}
