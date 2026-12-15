package com.swyp.vs.ai.domain;

/** 판결 방식. ai는 poll을 참조하지 않으므로 따로 둔다 (poll이 ai를 호출한다). */
public enum JudgeType {
    BINARY,
    SCALE
}
