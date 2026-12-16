package com.swyp.vs.auth;

/** 다른 도메인이 탈퇴 접수 여부를 확인하는 통로 */
public interface WithdrawalQuery {

    /** 탈퇴가 접수된 회원이면 {@code AUTH_REQUIRED}를 던진다. 회원 행을 잠근 뒤에 부르면 탈퇴 접수와 순서가 정해진다. */
    void requireNotWithdrawing(long memberId);
}
