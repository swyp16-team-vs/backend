package com.swyp.vs.auth;

import java.time.Instant;

/**
 * 비로그인 첫 판결을 로그인한 계정에 연결하고 판결 포인트를 소급한다. 로그인(콜백, 가입) 트랜잭션에 참여한다.
 * 투표는 auth가 참조할 수 없는 모듈이라 이 통로를 투표 쪽이 구현한다.
 */
public interface FirstVoteCredit {

    /** @param loginCompletedAt 기존 회원은 콜백, 신규 회원은 가입 완료 시각 */
    void linkEligibleVote(long memberId, long deviceId, Instant loginCompletedAt);
}
