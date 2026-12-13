package com.swyp.vs.auth.controller;

import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_ACCESS_TOKEN_INVALID;

import com.swyp.vs.auth.AuthenticatedMember;
import com.swyp.vs.auth.LoginUser;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkService;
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
    private final KakaoUnlinkService withdrawals;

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

        var identity = accessTokens
                .findBearerIdentity(request.getHeader(HttpHeaders.AUTHORIZATION))
                .orElseThrow(() -> new BusinessException(AUTH_ACCESS_TOKEN_INVALID));

        if (!members.existsById(identity.memberId()) || withdrawals.isWithdrawalRequested(identity.memberId())) {
            throw new BusinessException(AUTH_ACCESS_TOKEN_INVALID);
        }

        return new AuthenticatedMember(identity.memberId(), identity.deviceId());
    }
}
