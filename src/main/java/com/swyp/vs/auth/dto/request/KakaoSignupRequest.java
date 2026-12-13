package com.swyp.vs.auth.dto.request;

import java.util.List;

// 가입 시 동의항목사항
public record KakaoSignupRequest(List<Agreement> agreements) {

    public record Agreement(String type, String version, Boolean agreed) {}
}
