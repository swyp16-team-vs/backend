package com.swyp.vs.auth.controller;

import static com.swyp.vs.auth.exception.AuthErrorCode.*;
import static com.swyp.vs.auth.service.cookies.AuthCookies.cookie;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.dto.request.KakaoSignupRequest;
import com.swyp.vs.auth.dto.response.KakaoSignupResponse;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.filter.VisitorIdFilter;
import com.swyp.vs.auth.service.KakaoAuthService;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ErrorCode;

@RestController
@RequestMapping("/api/v1/auth/kakao")
@RequiredArgsConstructor
public class KakaoAuthController {

    private final KakaoAuthService auth;
    private final AuthProperties settings;

    /**
     *  /api/v1/auth/kakao/start
     *  로그인 시작 시 returnTo, fromFirstVote, visitor_id 를 반환
     *  인증 페이지로 redirect, visitor_id 쿠키를 10일간 유지
     */
    @GetMapping("/start")
    @RateLimited("login")
    public ResponseEntity<Void> start(
            @RequestParam(name = "returnTo", required = false) String returnTo,
            @RequestParam(name = "fromFirstVote", required = false) String firstVoteFlag,
            @RequestAttribute(VisitorIdFilter.LOGIN_VISITOR_ID) String visitorId) {
        try {
            return redirect(auth.start(returnTo, firstVoteFlag, visitorId)).build();

        } catch (BusinessException exception) {
            return redirectError(exception);
        } catch (DataAccessException | TransactionException exception) {
            return loginError(AUTH_TEMPORARILY_UNAVAILABLE);
        }
    }

    /**
     * /api/v1/auth/kakao/callback
     * 인증 콜백의 state, code, error 와 visitor_id 를 service 에 전달
     * refresh_token 쿠키를 설정하고 returnTo로 redirect
     */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(name = "state", required = false) String state,
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "error", required = false) String error,
            @CookieValue(name = "visitor_id", required = false) String visitorId) {
        try {
            var result = auth.callback(state, code, error, visitorId);
            var response = redirect(frontend(result.returnTo()));
            if (result.cookieName() != null) {
                String path = "refresh_token".equals(result.cookieName()) ? "/api/v1/auth" : "/";
                response.header(
                        HttpHeaders.SET_COOKIE,
                        cookie(result.cookieName(), result.cookieValue(), path, result.maxAge()));
            }
            return response.build();
        } catch (BusinessException exception) {
            return redirectError(exception);
        } catch (DataAccessException | TransactionException exception) {
            return loginError(AUTH_TEMPORARILY_UNAVAILABLE);
        }
    }

    /**
     * /api/v1/auth/kakao/signup
     * kakao_signup, visitor_id 쿠키와 body로 회원가입을 처리
     * 성공하면, refresh_token 쿠키를 설정하고 kakao_signup 쿠키를 만료한다.
     */
    @PostMapping(path = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited("login")
    public ResponseEntity<ApiResponse<KakaoSignupResponse>> signup(
            @CookieValue(name = "kakao_signup", required = false) String signupToken,
            @CookieValue(name = "visitor_id", required = false) String visitorId,
            @RequestBody KakaoSignupRequest request) {
        try {
            var result = auth.signup(signupToken, visitorId, request);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .header(
                            HttpHeaders.SET_COOKIE,
                            cookie("refresh_token", result.refreshToken(), "/api/v1/auth", result.refreshTtl()),
                            cookie("kakao_signup", "", "/", Duration.ZERO))
                    .body(ApiResponse.of(result.body()));
        } catch (DataAccessException | TransactionException exception) {
            throw new BusinessException(AUTH_SIGNUP_TEMPORARILY_UNAVAILABLE);
        }
    }

    /**
     * 요청 본문을 읽을 수 없으면 AUTH_INVALID_SIGNUP_REQUEST 반환
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail unreadableBody() {
        return problem(AUTH_INVALID_SIGNUP_REQUEST);
    }

    /**
     * 인증 오류를 PromblemDetail 로 변환.
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<?>  signupError(BusinessException exception, HttpServletRequest request) {
        // 1. 요청 제한에 걸린 경우
        if (exception.getErrorCode() == CommonErrorCode.COMMON_RATE_LIMITED) {
            return "GET".equals(request.getMethod())
                ? loginError(CommonErrorCode.COMMON_RATE_LIMITED)   // /start: 로그인 페이지로 이동
                : ResponseEntity.of(problem(CommonErrorCode.COMMON_RATE_LIMITED))
                .build();                                   // /signup: 429 JSON
        }

        // 2. 인증 오류가 아니면 그대로 던진다
        if (!(exception.getErrorCode() instanceof AuthErrorCode code)) {
            throw exception;
        }

        // 3. 인증 오류 응답
        ProblemDetail detail = problem(code);
        String field = switch (code) {
            case AUTH_AGE_CONFIRMATION_REQUIRED -> "agreements.MINIMUM_AGE";
            case AUTH_TERMS_CONFIRMATION_REQUIRED -> "agreements.TERMS";
            case AUTH_PRIVACY_AGREEMENT_MISSING -> "agreements.PRIVACY";
            default -> null;
        };
        if (field != null) {
            detail.setProperty("errors", List.of(Map.of("field", field, "message", code.message())));
        }
        return ResponseEntity.of(detail).build();
    }

    /**
     * HTTP 상태가 302인 인증오류는 로그인 페이지로 redirect 한다.
     */
    private ResponseEntity<Void> redirectError(BusinessException exception) {
        if (exception.getErrorCode() instanceof AuthErrorCode code && code.status() == HttpStatus.FOUND) {
            return loginError(code);
        }
        throw exception;
    }

    private ResponseEntity<Void> loginError(ErrorCode  code) {
        return redirect(frontend("/login?error=" + code.name())).build();
    }

    // 인증 오류 code와 message 로 ProblemDetail 을 생성한다.
    private static ProblemDetail problem(ErrorCode  code) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(code.status(), code.message());
        detail.setProperty("code", code.name());
        return detail;
    }

    // 설정된 프론트엔드 Origin 을 기준으로 전달받은 경로를 해석한다.
    private URI frontend(String path) {
        return settings.frontendOrigin().resolve(path);
    }

    // 대상 URI 를 Location 헤더에 설정한 302 응답 빌더를 생성한다.
    private static ResponseEntity.BodyBuilder redirect(URI location) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(location)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Referrer-Policy", "no-referrer");
    }
}
