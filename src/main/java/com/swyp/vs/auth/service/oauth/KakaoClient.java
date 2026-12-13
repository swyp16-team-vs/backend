package com.swyp.vs.auth.service.oauth;

import java.net.URI;

public interface KakaoClient {
    // state 를 포함한 카카오 인가 URL 을 생성한다.
    URI authorizationUri(String state);

    // code를 통해 카카오 사용자 식별자를 반환
    String exchangeCodeForSubject(String code);
}
