package com.swyp.vs.poll.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorDevice;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.poll.dto.response.ShareTokenResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.ShareTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** 토큰 검증은 auth의 테스트가 다루므로 여기서는 Authorization 헤더가 있으면 회원 1을, 없으면 비회원을 주입한다. 기기는 항상 7이다. */
@ExtendWith(MockitoExtension.class)
class ShareTokenControllerTest {

    private static final String URL = "/api/v1/polls/abc/share-tokens";

    @Mock
    private ShareTokenService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ShareTokenController(service))
                .setCustomArgumentResolvers(new OptionalLogin(), new Device())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 비로그인이면_회원_없이_발급하고_200과_토큰을_돌려준다() throws Exception {
        when(service.issue(eq("abc"), isNull(), eq(7L))).thenReturn(ShareTokenResponse.withoutBadges("tok"));

        mockMvc.perform(post(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").value("tok"))
                .andExpect(jsonPath("$.data.unlockedBadges").isEmpty());
    }

    @Test
    void 로그인이면_회원으로_발급한다() throws Exception {
        when(service.issue("abc", 1L, 7L)).thenReturn(ShareTokenResponse.withoutBadges("tok"));

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer x"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").value("tok"));
    }

    @Test
    void 삭제된_사연이면_404와_코드를_돌려준다() throws Exception {
        when(service.issue(eq("abc"), isNull(), eq(7L))).thenThrow(new BusinessException(PollErrorCode.POLL_DELETED));

        mockMvc.perform(post(URL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POLL_DELETED"));
    }

    private static class OptionalLogin implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(LoginUser.class);
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return request.getHeader(HttpHeaders.AUTHORIZATION) == null ? null : new AuthenticatedMember(1L, 9L);
        }
    }

    private static class Device implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(VisitorDevice.class);
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return 7L;
        }
    }
}
