package com.swyp.vs.auth.controller;

import com.swyp.vs.auth.service.VisitorDevices;
import com.swyp.vs.common.auth.VisitorDevice;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.util.WebUtils;

/** 웹 계층만 띄우는 테스트에서 서비스 빈 없이도 만들어지도록 {@link ObjectProvider}로 받는다. */
@Component
@RequiredArgsConstructor
public class VisitorDeviceArgumentResolver implements HandlerMethodArgumentResolver {

    private final ObjectProvider<VisitorDevices> devices;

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
        Cookie cookie = WebUtils.getCookie(request.getNativeRequest(HttpServletRequest.class), "visitor_id");
        if (cookie == null || !VisitorDevices.isValid(cookie.getValue())) {
            return null;
        }
        return devices.getObject().findOrCreate(cookie.getValue());
    }
}
