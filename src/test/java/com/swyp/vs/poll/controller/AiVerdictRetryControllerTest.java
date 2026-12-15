package com.swyp.vs.poll.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.dto.response.AiVerdictRetryResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.AiVerdictRetryService;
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
class AiVerdictRetryControllerTest {

    private static final String URL = "/api/v1/polls/abc/ai-verdict/retries";

    @Mock
    private AiVerdictRetryService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AiVerdictRetryController(service))
                .setCustomArgumentResolvers(new LoggedIn())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 시작하면_202와_남은_횟수를_돌려준다() throws Exception {
        when(service.retry(1L, "abc")).thenReturn(new AiVerdictRetryResponse("abc", AiVerdictStatus.PENDING, 2));

        mockMvc.perform(post(URL))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.slug").value("abc"))
                .andExpect(jsonPath("$.data.aiVerdictStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.remainingRetries").value(2));
    }

    @Test
    void 수동_재시도를_다_쓰면_429() throws Exception {
        when(service.retry(eq(1L), eq("abc")))
                .thenThrow(new BusinessException(PollErrorCode.AI_VERDICT_RETRY_LIMIT_EXCEEDED));

        mockMvc.perform(post(URL))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AI_VERDICT_RETRY_LIMIT_EXCEEDED"));
    }

    @Test
    void 글쓴이가_아니면_403() throws Exception {
        when(service.retry(eq(1L), eq("abc"))).thenThrow(new BusinessException(PollErrorCode.POLL_NOT_AUTHOR));

        mockMvc.perform(post(URL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_NOT_AUTHOR"));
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
