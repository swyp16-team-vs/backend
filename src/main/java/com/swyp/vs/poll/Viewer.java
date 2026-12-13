package com.swyp.vs.poll;

/** 조회하는 사람. 비로그인이면 memberId가, 기기를 모르면 deviceId가 null이다. */
public record Viewer(Long memberId, Long deviceId) {

    public static Viewer anonymous() {
        return new Viewer(null, null);
    }
}
