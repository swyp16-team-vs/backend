package com.swyp.vs.auth;

/**
 * 회원가입이 완료된 회원의 ID와 첫행동 보너스 지급 자격을 전달한다.
 * 포인트 모듈에서는 가입 시점에 확정된 지급자격을 확인한다.
 */
public record MemberRegisteredEvent(long memberId, boolean firstBonusEligible) {}
