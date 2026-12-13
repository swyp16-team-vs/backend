package com.swyp.vs.common.auth;

/** 검증된 Access Token으로 식별한 회원과 기기 */
public record AuthenticatedMember(long memberId, long deviceId) {}
