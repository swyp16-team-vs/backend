package com.swyp.vs.common.notification;

/** 운영자에게 알린다. 구현은 실패해도 호출한 쪽에 예외를 던지지 않는다. */
public interface AlertNotifier {

    /** 본문, 토큰, 개인 식별 정보는 넣지 않는다. */
    void send(String message);
}
