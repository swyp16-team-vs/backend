package com.swyp.vs.auth.exception;

import static org.springframework.http.HttpStatus.*;

import com.swyp.vs.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AuthErrorCode implements ErrorCode {
    AUTH_REQUIRED(UNAUTHORIZED, "로그인이 필요해요."),
    AUTH_ACCESS_TOKEN_EXPIRED(UNAUTHORIZED, "액세스 토큰이 만료되었어요."),
    AUTH_INVALID_RETURN_PATH(FOUND, "허용되지 않은 복귀 경로입니다."),
    AUTH_INVALID_FIRST_VOTE_POPUP_FLAG(FOUND, "첫 판결 팝업 값이 올바르지 않습니다."),
    AUTH_INVALID_STATE(FOUND, "인증 요청이 만료됐거나 이미 사용됐습니다."),
    AUTH_INVALID_CALLBACK(FOUND, "카카오 인증 응답이 올바르지 않습니다."),
    AUTH_KAKAO_CANCELLED(FOUND, "카카오 인증이 취소됐습니다."),
    AUTH_KAKAO_FAILED(FOUND, "카카오 인증에 실패했습니다."),
    AUTH_TEMPORARILY_UNAVAILABLE(FOUND, "잠시 후 다시 로그인해 주세요."),
    AUTH_INVALID_SIGNUP_REQUEST(BAD_REQUEST, "가입 요청을 확인해 주세요."),
    AUTH_SIGNUP_SESSION_INVALID(UNAUTHORIZED, "카카오 인증부터 다시 진행해 주세요."),
    AUTH_ACCOUNT_ALREADY_EXISTS(CONFLICT, "이미 가입된 카카오 계정입니다."),
    AUTH_AGREEMENT_VERSION_MISMATCH(CONFLICT, "최신 동의 항목을 확인해 주세요."),
    AUTH_AGE_CONFIRMATION_REQUIRED(HttpStatus.valueOf(422), "만 14세 이상 여부를 확인해 주세요."),
    AUTH_TERMS_CONFIRMATION_REQUIRED(HttpStatus.valueOf(422), "이용약관 동의가 필요합니다."),
    AUTH_PRIVACY_AGREEMENT_MISSING(HttpStatus.valueOf(422), "개인정보 수집·이용 동의가 필요합니다."),
    AUTH_SIGNUP_TEMPORARILY_UNAVAILABLE(SERVICE_UNAVAILABLE, "잠시 후 가입을 다시 시도해 주세요."),
    AUTH_REFRESH_TOKEN_REUSED(UNAUTHORIZED, "로그인이 만료됐어요. 다시 로그인해 주세요."),
    AUTH_INVALID_ORIGIN(FORBIDDEN, "허용되지 않은 요청 출처입니다."),
    AUTH_REFRESH_UNAVAILABLE(SERVICE_UNAVAILABLE, "잠시 후 다시 시도해 주세요."),
    AUTH_REFRESH_TOKEN_INVALID(UNAUTHORIZED, "세션이 만료됐습니다. 다시 로그인해 주세요."),
    AUTH_LOGOUT_UNAVAILABLE(SERVICE_UNAVAILABLE, "로그아웃을 완료하지 못했어요. 잠시 후 다시 시도해 주세요."),
    AUTH_ACCESS_TOKEN_INVALID(UNAUTHORIZED, "로그인이 필요하거나 세션이 만료됐습니다. 다시 로그인해 주세요."),
    MEMBER_WITHDRAWAL_CONFIRMATION_INVALID(BAD_REQUEST, "탈퇴 문구를 정확히 입력해 주세요."),

    MEMBER_WITHDRAWAL_UNAVAILABLE(
        SERVICE_UNAVAILABLE,
        "탈퇴 요청을 접수하지 못했어요. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    // 인증 오류별 http 상태와 안내 문구를 저장한다.
    AuthErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String message() {
        return message;
    }
}
