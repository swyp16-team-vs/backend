package com.swyp.vs.report.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportTargetType;
import com.swyp.vs.report.dto.response.ReportResponse;
import com.swyp.vs.report.exception.ReportErrorCode;
import com.swyp.vs.report.service.ReportService;
import com.swyp.vs.report.service.ReportService.ReportResult;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 토큰 검증은 auth의 테스트가 다루므로 여기서는 Authorization 헤더가 있으면 회원 1을, 없으면 비회원을 주입한다.
 * 방문자 필터가 넣는 기기는 7이다.
 */
@ExtendWith(MockitoExtension.class)
class ReportControllerTest {

    private static final String URL = "/api/v1/reports";
    private static final String BODY = """
            {"targetType": "POLL", "targetId": "abc", "reason": "HATE_SPEECH"}
            """;
    private static final ReportResponse RESPONSE =
            new ReportResponse(ReportTargetType.POLL, "abc", Instant.parse("2026-12-08T03:20:00Z"));

    @Mock
    private ReportService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ReportController(service))
                .setCustomArgumentResolvers(new OptionalLogin())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 새로_접수하면_201과_접수_결과를_돌려준다() throws Exception {
        when(service.report(isNull(), eq(7L), eq(ReportTargetType.POLL), eq("abc"), eq(ReportReason.HATE_SPEECH)))
                .thenReturn(new ReportResult(RESPONSE, true));

        mockMvc.perform(request(true).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.targetType").value("POLL"))
                .andExpect(jsonPath("$.data.targetId").value("abc"))
                .andExpect(jsonPath("$.data.reportedAt").value("2026-12-08T03:20:00Z"));
    }

    @Test
    void 반복_신고면_200을_돌려준다() throws Exception {
        when(service.report(isNull(), eq(7L), any(), any(), any())).thenReturn(new ReportResult(RESPONSE, false));

        mockMvc.perform(request(true).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
    }

    @Test
    void 로그인이면_회원으로_신고한다() throws Exception {
        when(service.report(eq(1L), eq(7L), any(), any(), any())).thenReturn(new ReportResult(RESPONSE, true));

        mockMvc.perform(request(true)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer x")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void 없는_사유면_400이다() throws Exception {
        mockMvc.perform(request(true).contentType(MediaType.APPLICATION_JSON).content("""
                                {"targetType": "POLL", "targetId": "abc", "reason": "OTHER"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verifyNoInteractions(service);
    }

    @Test
    void 필수_값이_없으면_400이다() throws Exception {
        mockMvc.perform(request(true).contentType(MediaType.APPLICATION_JSON).content("""
                        {"targetType": "POLL", "targetId": " "}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verifyNoInteractions(service);
    }

    @Test
    void 신고할_수_없는_대상이면_404와_코드를_돌려준다() throws Exception {
        when(service.report(isNull(), eq(7L), any(), any(), any()))
                .thenThrow(new BusinessException(ReportErrorCode.REPORT_TARGET_NOT_FOUND));

        mockMvc.perform(request(true).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORT_TARGET_NOT_FOUND"));
    }

    @Test
    void 유효한_쿠키_없이_신고하면_400이다() throws Exception {
        mockMvc.perform(request(false).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_VISITOR_REQUIRED"));
        verifyNoInteractions(service);
    }

    private static MockHttpServletRequestBuilder request(boolean hadValidCookie) {
        return post(URL).requestAttr(VisitorContext.ATTRIBUTE, new VisitorContext(7L, hadValidCookie));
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
}
