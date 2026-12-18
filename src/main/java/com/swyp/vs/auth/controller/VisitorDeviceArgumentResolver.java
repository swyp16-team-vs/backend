package com.swyp.vs.auth.controller;

import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.auth.VisitorDevice;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** 첫 요청에서도 필터가 이미 저장한 기기를 주입한다. 쿠키를 다시 읽거나 DB를 조회하지 않는다. */
/** 웹 계층만 띄우는 테스트에서 서비스 빈 없이도 만들어지도록 {@link ObjectProvider}로 받는다. */
@Component
public class VisitorDeviceArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(VisitorDevice.class);
    }

    @Override
    public Long resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer container,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        var visitor = (VisitorContext) request.getAttribute(VisitorContext.ATTRIBUTE, NativeWebRequest.SCOPE_REQUEST);
        return visitor == null ? null : visitor.deviceId();
    }
}
