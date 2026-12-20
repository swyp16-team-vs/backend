package com.swyp.vs.reward.domain;

/** 포인트 적립 사유. 같은 근거 이벤트에서 사유가 다르면 별도 행으로 적립된다. */
public enum PointAction {
    ATTENDANCE,
    FIRST_ATTENDANCE,
    ATTENDANCE_STREAK_7,
    FIRST_POLL,
    POLL_REGISTRATION,
    // 회수는 별도 사유로 둬서 마이너스 행이 그날 +20 지급 건수에 섞이지 않게 한다.
    POLL_REGISTRATION_REVOKED,
    FIRST_VOTE,
    VOTE,
    VOTE_FULL_READ,
    VOTE_REASON,
    VOTE_OTHER_OPINION,
    VOTE_STREAK_5,
    SHARE_INFLOW,
    POLL_VOTES_10
}
