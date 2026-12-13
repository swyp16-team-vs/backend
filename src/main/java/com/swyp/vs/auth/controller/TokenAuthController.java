package com.swyp.vs.auth.controller;

import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_INVALID_ORIGIN;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_LOGOUT_UNAVAILABLE;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_REFRESH_TOKEN_REUSED;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_REFRESH_UNAVAILABLE;
import static com.swyp.vs.auth.service.cookies.AuthCookies.cookie;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.dto.response.RefreshTokenResponse;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.service.cookies.RefreshTokenService;
import com.swyp.vs.auth.service.cookies.RefreshTokenService.Rotation;
import com.swyp.vs.auth.service.cookies.RefreshTokenService.RotationFailure;
import com.swyp.vs.common.response.ApiResponse;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class TokenAuthController {
    private static final String REFRESH_COOKIE = "refresh_token";
    private static final String COOKIE_PATH = "/api/v1/auth";
    private final RefreshTokenService refreshTokens;
    private final AuthProperties settings;

    /**
     * /api/v1/refresh : refresh token rotation
     * new refresh token 을 쿠키로, 새로운 access token 은 응답 본문으로 반환한다.
     */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String origin,
            @CookieValue(name = REFRESH_COOKIE, required = false) String rawToken) {
        if (!settings.frontendOrigin().toString().equals(origin)) {
            return sessionError(AUTH_INVALID_ORIGIN, false);
        }

        RefreshTokenService.RotationResult result;

        try {
            result = refreshTokens.rotate(rawToken);
        } catch (TransientDataAccessException | CannotCreateTransactionException e) {
            return sessionError(AUTH_REFRESH_UNAVAILABLE, false);
        }

        return switch (result) {
            case Rotation rotation ->
                ResponseEntity.ok()
                        .header(HttpHeaders.CACHE_CONTROL, "no-store")
                        .header(
                                HttpHeaders.SET_COOKIE,
                                cookie(REFRESH_COOKIE, rotation.refreshToken(), COOKIE_PATH, rotation.refreshTtl()))
                        .body(ApiResponse.of(new RefreshTokenResponse(rotation.accessToken())));
            case RotationFailure failure ->
                sessionError(
                        failure == RotationFailure.REUSED ? AUTH_REFRESH_TOKEN_REUSED : AUTH_REFRESH_TOKEN_INVALID,
                        true);
        };
    }

    /**
     * /api/v1/auth/logout
     * 요청 origin 을 확인하고, 현재 기기의 재발급 세션을 종료한다.
     * 세션이 없거나 이미 종료된 경우에도 refresh 쿠키를 만료하고 204를 반환한다.
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout(
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String origin,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @CookieValue(name = REFRESH_COOKIE, required = false) String rawToken) {

        if (!settings.frontendOrigin().toString().equals(origin)) {
            return sessionError(AUTH_INVALID_ORIGIN, false);
        }

        try {
            refreshTokens.logout(rawToken, authorization);
        } catch (TransientDataAccessException | CannotCreateTransactionException e) {
            return sessionError(AUTH_LOGOUT_UNAVAILABLE, false);
        }

        return ResponseEntity.noContent()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie(REFRESH_COOKIE, "", COOKIE_PATH, Duration.ZERO))
                .build();
    }

    /**
     * 토큰 api 의 오류를 ProblemDetail 응답으로 만든다.
     */
    private ResponseEntity<ProblemDetail> sessionError(AuthErrorCode error, boolean clearRefreshCookie) {
        var problem = ProblemDetail.forStatusAndDetail(error.status(), error.message());
        problem.setProperty("code", error.name());
        problem.setProperty("errors", List.of());

        var response = ResponseEntity.status(error.status())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header(HttpHeaders.CACHE_CONTROL, "no-store");

        if (clearRefreshCookie) {
            response.header(HttpHeaders.SET_COOKIE, cookie(REFRESH_COOKIE, "", COOKIE_PATH, Duration.ZERO));
        }

        return response.body(problem);
    }
}
