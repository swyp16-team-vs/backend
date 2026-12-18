package com.swyp.vs.poll.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.auth.controller.VisitorDeviceArgumentResolver;
import com.swyp.vs.auth.filter.VisitorIdFilter;
import com.swyp.vs.auth.service.VisitorDevices;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.dto.response.CreatePollResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollCreateService;
import com.swyp.vs.poll.service.PollCreateService.Result;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** 토큰 검증은 auth의 테스트가 다루므로 여기서는 로그인한 회원을 바로 주입한다. */
@ExtendWith(MockitoExtension.class)
class PollCreateControllerTest {

    private static final String URL = "/api/v1/polls";
    private static final String KEY = "5b0c3f0e-8a47-4d1b-9c52-3e6f1a7d2b90";
    private static final String BODY = """
            {
              "title": "오늘 점심 뭐 먹을까요?",
              "category": "DAILY",
              "judgeType": "BINARY",
              "duration": "HOURS_24",
              "optionA": "짜장면",
              "optionB": "짬뽕",
              "reasonOptions": [
                {"side": "A", "body": "짜장면이 더 든든해요"},
                {"side": "B", "body": "얼큰한 게 당기는 날이에요", "edited": true}
              ]
            }
            """;

    @Mock
    private PollCreateService service;

    @Mock
    private VisitorDevices visitors;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PollController(null, service))
                .addFilters(new VisitorIdFilter(visitors))
                .setCustomArgumentResolvers(new LoggedIn(), new VisitorDeviceArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 등록하면_201과_slug를_돌려주고_사연_id와_보상은_담지_않는다() throws Exception {
        when(service.create(eq(1L), eq(7L), eq(KEY), any()))
                .thenReturn(new Result(
                        new CreatePollResponse(
                                "k3JfQ9xYp2LmVb7TnA4sWe",
                                "오늘 점심 뭐 먹을까요?",
                                Category.DAILY,
                                JudgeType.BINARY,
                                "짜장면",
                                "짬뽕",
                                "",
                                Instant.parse("2026-12-08T09:00:00Z"),
                                AiVerdictStatus.PENDING,
                                false,
                                null),
                        false));

        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andExpect(cookie().exists("visitor_id"))
                .andExpect(jsonPath("$.data.slug").value("k3JfQ9xYp2LmVb7TnA4sWe"))
                .andExpect(jsonPath("$.data.aiVerdictStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.privacyWarning").value(false))
                .andExpect(jsonPath("$.data.expiresAt").value("2026-12-08T09:00:00Z"))
                .andExpect(jsonPath("$.data.reward").isEmpty())
                .andExpect(jsonPath("$.data.id").doesNotExist());
    }

    @Test
    void 멱등_키_헤더가_없으면_400() throws Exception {
        mockMvc.perform(newVisitorRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
    }

    @Test
    void 필수_값이_없거나_길이가_넘으면_필드_오류를_돌려준다() throws Exception {
        String body = """
                {"title": "가", "category": "DAILY", "judgeType": "BINARY", "duration": "HOURS_24",
                 "optionA": "짜장면", "optionB": "", "reasonOptions": []}
                """;

        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'title')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'optionB')]").isNotEmpty());
    }

    @Test
    void 이유가_일곱_개를_넘으면_400() throws Exception {
        String reason = "{\"side\": \"COMMON\", \"body\": \"이유\"}";
        String body = "{\"title\": \"점심 뭐 먹지\", \"category\": \"DAILY\", \"judgeType\": \"SCALE\","
                + " \"duration\": \"HOURS_24\", \"optionA\": \"a\", \"optionB\": \"b\", \"reasonOptions\": ["
                + String.join(",", java.util.Collections.nCopies(7, reason)) + "]}";

        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reasonOptions"));
    }

    @Test
    void 알_수_없는_카테고리는_400() throws Exception {
        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("DAILY", "UNKNOWN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 하루_상한을_넘으면_429() throws Exception {
        when(service.create(eq(1L), eq(7L), eq(KEY), any()))
                .thenThrow(new BusinessException(PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED));

        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("POLL_DAILY_LIMIT_EXCEEDED"));
    }

    @Test
    void 욕설이면_400과_문제_필드를_알린다() throws Exception {
        when(service.create(eq(1L), eq(7L), eq(KEY), any()))
                .thenThrow(new BusinessException(
                        ModerationErrorCode.MODERATION_PROFANITY_DETECTED,
                        List.of(new ValidationError("title", "욕설이나 혐오 표현이 들어 있어요"))));

        mockMvc.perform(newVisitorRequest()
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MODERATION_PROFANITY_DETECTED"))
                .andExpect(jsonPath("$.errors[0].field").value("title"));
    }

    @Test
    void 요청의_방문_기기를_작성자_기기로_전달한다() throws Exception {
        when(visitors.findExistingDeviceId("visitor-1")).thenReturn(Optional.of(7L));
        when(service.create(eq(1L), eq(7L), eq(KEY), any()))
                .thenThrow(new BusinessException(PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED));

        mockMvc.perform(post(URL)
                        .cookie(new Cookie("visitor_id", "visitor-1"))
                        .header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests());

        verify(visitors).findExistingDeviceId("visitor-1");
        verify(service).create(eq(1L), eq(7L), eq(KEY), any());
    }

    private MockHttpServletRequestBuilder newVisitorRequest() {
        when(visitors.findOrCreate(anyString())).thenReturn(7L);
        return post(URL);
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
            return new AuthenticatedMember(1L, 2L);
        }
    }
}
