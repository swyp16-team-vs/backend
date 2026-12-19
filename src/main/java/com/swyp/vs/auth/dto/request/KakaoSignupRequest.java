package com.swyp.vs.auth.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

// 가입 시 동의항목사항과 선택 입력인 프로필 캐릭터(1~9, 없으면 1)
public record KakaoSignupRequest(
        List<Agreement> agreements,
        @JsonProperty("img_profile") Integer imgProfile) {

    public record Agreement(String type, String version, Boolean agreed) {}
}
