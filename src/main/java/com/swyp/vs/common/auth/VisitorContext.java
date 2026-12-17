package com.swyp.vs.common.auth;

/**
 * 공개 API가 사용하는 요청 단위의 방문 기기다.
 * deviceId는 첫 요청에서도 이미 저장된 기기다.
 * hadValidCookie는 브라우저가 이번 요청에 유효한 쿠키를 실어 보냈을 때만 true다.
 */
public record VisitorContext(long deviceId, boolean hadValidCookie) {
    public static final String ATTRIBUTE = "com.swyp.vs.visitorContext";
}
