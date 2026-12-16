package com.swyp.vs.auth.service;

/**
 * 카카오 연결 해제 웹훅 접수 인터페이스.
 *
 * 검증된 연결 해제 요청을 접수하고 후속 처리를 시작한다.
 * 저장 방식은 구현체에서 결정한다.
 */
public interface UnlinkInbox {

    /**
     * 카카오 연결 해제 요청을 접수한다.
     *
     * @param subject 카카오 회원번호
     */
    void receive(String subject);
}
