package com.swyp.vs.ai.domain;

/** 양자택일은 A, B, 정도형은 COMMON을 쓴다. */
public enum Side {
    A,
    B,
    COMMON;

    public boolean matches(JudgeType judgeType) {
        return (this == COMMON) == (judgeType == JudgeType.SCALE);
    }
}
