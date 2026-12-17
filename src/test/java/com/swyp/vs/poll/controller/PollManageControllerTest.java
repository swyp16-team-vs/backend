package com.swyp.vs.poll.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollDeleteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** 토큰 검증은 auth의 테스트가 다루므로 여기서는 로그인한 회원을 바로 주입한다. */
@ExtendWith(MockitoExtension.class)
class PollManageControllerTest {

    private static final String URL = "/api/v1/polls/abc";

    @Mock
    private PollDeleteService deleteService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PollManageController(deleteService))
                .setCustomArgumentResolvers(new LoggedIn())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 삭제하면_본문_없이_204() throws Exception {
        mockMvc.perform(delete(URL))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(deleteService).delete(1L, "abc");
    }

    @Test
    void 남의_사연이면_403() throws Exception {
        doThrow(new BusinessException(PollErrorCode.POLL_NOT_AUTHOR))
                .when(deleteService)
                .delete(1L, "abc");

        mockMvc.perform(delete(URL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_NOT_AUTHOR"));
    }

    @Test
    void 없는_사연이면_404() throws Exception {
        doThrow(new BusinessException(PollErrorCode.POLL_NOT_FOUND))
                .when(deleteService)
                .delete(1L, "abc");

        mockMvc.perform(delete(URL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POLL_NOT_FOUND"));
    }

    private static class LoggedIn implements HandlerMethodArgumentResolver {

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
            return new AuthenticatedMember(1L, 1L);
        }
    }
}
