package com.swyp.vs.reward.domain;

/** 포인트 적립 사유. 같은 근거 이벤트에서 사유가 다르면 별도 행으로 적립된다. */
public enum PointAction {
    ATTENDANCE,
    FIRST_ATTENDANCE,
    ATTENDANCE_STREAK_7
}
