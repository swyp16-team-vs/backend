package com.swyp.vs.reward;

/** 출석 기록과 출석 포인트 적립의 공개 통로. 하루 한 번만 반영되므로 여러 번 호출해도 된다. */
public interface AttendanceRecorder {

    /** 로그인 회원의 오늘(KST) 출석을 처리한다. 자체 트랜잭션에서 실행한다. */
    void attendToday(long memberId, long deviceId);

    /** 가입 트랜잭션 안에서 가입일 출석을 처리한다. 자격이 있으면 첫 출석 보너스를 더한다. */
    void attendOnSignup(long memberId, long deviceId, boolean firstBonusEligible);
}
