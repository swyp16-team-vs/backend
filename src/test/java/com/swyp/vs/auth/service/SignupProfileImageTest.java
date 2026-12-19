package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SignupProfileImageTest {

    @Test
    void 캐릭터를_보내지_않으면_1번을_쓴다() {
        assertThat(KakaoAuthService.validateProfileImage(null)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 9})
    void 범위_안의_캐릭터는_그대로_쓴다(int imgProfile) {
        assertThat(KakaoAuthService.validateProfileImage(imgProfile)).isEqualTo(imgProfile);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 10, -1})
    void 범위_밖의_캐릭터는_가입_요청_오류다(int imgProfile) {
        assertThatThrownBy(() -> KakaoAuthService.validateProfileImage(imgProfile))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(AuthErrorCode.AUTH_INVALID_SIGNUP_REQUEST);
    }
}
