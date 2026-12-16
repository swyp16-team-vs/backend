package com.swyp.vs.auth.controller;

import static com.swyp.vs.auth.exception.AuthErrorCode.*;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

@Component
@RequiredArgsConstructor
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {
    private final JwtAccessTokenIssuer accessTokens;
    private final MemberQuery members;
    private final WithdrawalService withdrawals;
    private final AuthProperties settings;

    /**
     * 컨트롤러 인자에 @LoginUser 가 붙었는지 확인
     * 인증이 필요한 인자만 이 resolver 가 처리
     */
    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(LoginUser.class);
    }

    /**
     * authorization 헤더의 Bearer 토큰을 검증, 회원이 존재하는지 확인
     * 두 검증을 통과 -> 회원ID 와 기기ID를 컨트롤러 인자에 주입
     * 헤더가 아예 비어있는 경우 -> 비회원으로 처리(투표 기능)
     */
    @Override
    public AuthenticatedMember resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer container,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {

        if (parameter.getParameterType() != AuthenticatedMember.class) {
            throw new IllegalStateException("@LoginUser는 AuthenticatedMember 인자에 사용해야 합니다.");
        }

        LoginUser loginUser = parameter.getParameterAnnotation(LoginUser.class);
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);

        /* 헤더가 아예 생략된 경우에만 비회원으로 처리
         * 로그인한 사용자의 토큰이 만료되었을 때 투표가 비회원 명의로 저장되는 일을 방지
         */
        if (authorization == null && loginUser != null && loginUser.optional()) {
            if (loginUser.requireOrigin()) {
                validateOrigin(request.getHeader(HttpHeaders.ORIGIN));
            }
            return null;
        }

        var identity = accessTokens.requireBearerIdentity(request.getHeader(HttpHeaders.AUTHORIZATION));

        if (!members.existsById(identity.memberId()) || withdrawals.isWithdrawalRequested(identity.memberId())) {
            throw new BusinessException(AUTH_REQUIRED);
        }

        if (loginUser != null && loginUser.requireOrigin()) {
            validateOrigin(request.getHeader(HttpHeaders.ORIGIN));
        }

        return new AuthenticatedMember(identity.memberId(), identity.deviceId());
    }

    /**
     * origin 검증
     */
    private void validateOrigin(String origin) {
        if (!settings.frontendOrigin().toString().equals(origin)) {
            throw new BusinessException(AUTH_INVALID_ORIGIN);
        }
    }
}
