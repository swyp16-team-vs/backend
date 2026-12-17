package com.swyp.vs.poll.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollDeleteService;
import com.swyp.vs.poll.service.PollEditService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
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
    private PollEditService editService;

    @Mock
    private PollDeleteService deleteService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PollManageController(editService, deleteService))
                .setCustomArgumentResolvers(new LoggedIn())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 수정하면_200과_수정_후_사연을_돌려준다() throws Exception {
        when(editService.edit(eq(1L), eq("abc"), any()))
                .thenReturn(new EditPollResponse(
                        "abc",
                        "저녁 메뉴",
                        Category.DAILY,
                        JudgeType.BINARY,
                        "짜장면",
                        "짬뽕",
                        "",
                        Instant.parse("2026-12-07T21:00:00Z"),
                        AiVerdictStatus.PENDING,
                        false,
                        List.of(new EditPollResponse.Reason(Side.A, "든든해요", false))));

        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content("""
                                {"title": "저녁 메뉴", "duration": "HOURS_12",
                                 "reasonOptions": [{"side": "A", "body": "든든해요"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("저녁 메뉴"))
                .andExpect(jsonPath("$.data.aiVerdictStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.expiresAt").value("2026-12-07T21:00:00Z"))
                .andExpect(jsonPath("$.data.reasonOptions[0].edited").value(false))
                .andExpect(jsonPath("$.data.id").doesNotExist());

        var request = ArgumentCaptor.forClass(EditPollRequest.class);
        verify(editService).edit(eq(1L), eq("abc"), request.capture());
        // 보내지 않은 항목은 null로 남아 수정하지 않는다.
        assertThat(request.getValue().optionA()).isNull();
        assertThat(request.getValue().reasonOptions().getFirst().edited()).isFalse();
    }

    @Test
    void 아무_항목도_보내지_않으면_400() throws Exception {
        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verifyNoInteractions(editService);
    }

    @Test
    void 공백만_보내거나_길이가_넘으면_필드_오류를_돌려준다() throws Exception {
        mockMvc.perform(patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"   \", \"optionA\": \"" + "가".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'title')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'optionA')]").isNotEmpty());
        verifyNoInteractions(editService);
    }

    @Test
    void 설명은_빈_문자열로_보낼_수_있다() throws Exception {
        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void 투표가_있으면_409() throws Exception {
        when(editService.edit(eq(1L), eq("abc"), any())).thenThrow(new BusinessException(PollErrorCode.POLL_HAS_VOTES));

        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content("{\"category\": \"LOVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLL_HAS_VOTES"));
    }

    @Test
    void 이미_지난_기한이면_400() throws Exception {
        when(editService.edit(eq(1L), eq("abc"), any()))
                .thenThrow(new BusinessException(PollErrorCode.POLL_DURATION_ALREADY_PASSED));

        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content("{\"duration\": \"HOURS_3\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POLL_DURATION_ALREADY_PASSED"));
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
