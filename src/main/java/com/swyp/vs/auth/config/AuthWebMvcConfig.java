package com.swyp.vs.auth.config;

import com.swyp.vs.auth.controller.LoginUserArgumentResolver;
import com.swyp.vs.auth.controller.VisitorDeviceArgumentResolver;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class AuthWebMvcConfig implements WebMvcConfigurer {
    private final LoginUserArgumentResolver loginUserResolver;
    private final VisitorDeviceArgumentResolver visitorDeviceResolver;

    /**
     * MVC에 LoginUserArgumentResolver를 등록한다.
     * 컨트롤러에서 @LoginUser가 붙은 매개변수로 로그인한 회원 정보를 받을 수 있게 한다.
     */
    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(loginUserResolver);
        resolvers.add(visitorDeviceResolver);
    }
}
