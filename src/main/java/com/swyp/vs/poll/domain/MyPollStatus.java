package com.swyp.vs.poll.domain;

/** 내 사연 목록의 진행 상태 필터. 서버 시각 기준으로 마감 전이면 OPEN이다. */
public enum MyPollStatus {
    OPEN,
    CLOSED
}
