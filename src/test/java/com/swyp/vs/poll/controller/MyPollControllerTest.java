package com.swyp.vs.poll.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.MyPollStatus;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.MyPollCardResponse;
import com.swyp.vs.poll.dto.response.MyPollDetailResponse;
import com.swyp.vs.poll.dto.response.MyPollListMeta;
import com.swyp.vs.poll.dto.response.MyPollPage;
import com.swyp.vs.poll.dto.response.PollCardResult;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.MyPollService;
import java.time.Instant;
import java.util.List;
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
class MyPollControllerTest {

    private static final String URL = "/api/v1/members/me/polls";
    private static final Instant EXPIRES = Instant.parse("2026-12-08T09:00:00Z");

    @Mock
    private MyPollService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new MyPollController(service))
                .setCustomArgumentResolvers(new LoggedIn())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 목록은_카드와_건수를_돌려준다() throws Exception {
        var card = new MyPollCardResponse(
                "abc",
                "점심",
                Category.DAILY,
                JudgeType.BINARY,
                12,
                new PollCardResult(6, 4),
                EXPIRES,
                false,
                Visibility.PUBLIC);
        when(service.getMyPolls(1L, MyPollStatus.OPEN, 0, 10))
                .thenReturn(new MyPollPage(List.of(card), new MyPollListMeta(0, 10, 1, 1, 5, false)));

        mockMvc.perform(get(URL).param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("abc"))
                .andExpect(jsonPath("$.data[0].result.aCount").value(6))
                .andExpect(jsonPath("$.data[0].result.bCount").value(4))
                .andExpect(jsonPath("$.data[0].visibility").value("PUBLIC"))
                .andExpect(jsonPath("$.meta.page").value(0))
                .andExpect(jsonPath("$.meta.totalElements").value(1))
                .andExpect(jsonPath("$.meta.openCount").value(1))
                .andExpect(jsonPath("$.meta.closedCount").value(5))
                .andExpect(jsonPath("$.meta.hasNext").value(false));
    }

    @Test
    void 상태를_생략하면_전체를_조회한다() throws Exception {
        when(service.getMyPolls(1L, null, 0, 10))
                .thenReturn(new MyPollPage(List.of(), new MyPollListMeta(0, 10, 0, 0, 0, false)));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void 잘못된_상태는_400() throws Exception {
        mockMvc.perform(get(URL).param("status", "DONE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verifyNoInteractions(service);
    }

    @Test
    void 크기가_범위를_벗어나면_400() throws Exception {
        mockMvc.perform(get(URL).param("size", "21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        mockMvc.perform(get(URL).param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verifyNoInteractions(service);
    }

    @Test
    void 현황은_판결_상태와_수정_가능_여부를_돌려준다() throws Exception {
        var detail = new MyPollDetailResponse(
                "abc",
                "점심",
                Category.DAILY,
                JudgeType.BINARY,
                "짜장면",
                "짬뽕",
                "",
                EXPIRES.minusSeconds(3600),
                EXPIRES,
                false,
                Visibility.PUBLIC,
                0,
                AiVerdictStatus.PENDING,
                3,
                true,
                List.of(new MyPollDetailResponse.Reason(Side.A, "든든해요", false)));
        when(service.getMyPoll(1L, "abc")).thenReturn(detail);

        mockMvc.perform(get(URL + "/abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiVerdictStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.aiVerdictRetriesRemaining").value(3))
                .andExpect(jsonPath("$.data.canEdit").value(true))
                .andExpect(jsonPath("$.data.reasonOptions[0].edited").value(false))
                .andExpect(jsonPath("$.meta").doesNotExist());
    }

    @Test
    void 남의_사연이면_403() throws Exception {
        when(service.getMyPoll(1L, "abc")).thenThrow(new BusinessException(PollErrorCode.POLL_NOT_AUTHOR));

        mockMvc.perform(get(URL + "/abc"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_NOT_AUTHOR"));
    }

    @Test
    void 삭제된_사연이면_404() throws Exception {
        when(service.getMyPoll(1L, "abc")).thenThrow(new BusinessException(PollErrorCode.POLL_DELETED));

        mockMvc.perform(get(URL + "/abc"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POLL_DELETED"));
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
