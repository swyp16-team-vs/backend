package com.swyp.vs.ai;

import java.util.OptionalLong;

/** 의미 없는 내용 검사의 AI 호출 기록. 계정당 하루 상한(KST)을 DB 기록으로 센다. */
public interface TextCheckAiCalls {

    /** 하루 상한 안이면 PENDING 기록을 남기고 id를 돌려준다. 넘었으면 비어 있다. */
    OptionalLong reserve(long memberId);

    void succeed(long callId);

    void fail(long callId);
}
