package com.swyp.vs.ai.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.ai.dto.response.ReasonSuggestionResponse;
import com.swyp.vs.ai.service.ReasonSuggestionService;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** 토큰 검증은 auth의 테스트가 다루므로 여기서는 로그인한 회원을 바로 주입한다. */
@ExtendWith(MockitoExtension.class)
class ReasonSuggestionControllerTest {

    @Mock
    private ReasonSuggestionService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ReasonSuggestionController(service))
                .setCustomArgumentResolvers(new LoggedIn())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 제목과_카테고리_없이도_생성한_제목과_이유와_남은_횟수를_돌려준다() throws Exception {
        when(service.suggest(anyLong(), any()))
                .thenReturn(new ReasonSuggestionResponse(
                        "점심 뭐 먹을까?", List.of(new ReasonSuggestionResponse.Reason(Side.A, "든든해요")), 12));

        request("""
                {"judgeType":"BINARY","optionA":"짜장면","optionB":"짬뽕"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("점심 뭐 먹을까?"))
                .andExpect(jsonPath("$.data.reasonOptions[0].side").value("A"))
                .andExpect(jsonPath("$.data.remainingToday").value(12));
    }

    @Test
    void 제목이_짧으면_400과_필드를_돌려준다() throws Exception {
        request("""
                {"title":"점","judgeType":"BINARY","optionA":"짜장면","optionB":"짬뽕"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("title"));
        verifyNoInteractions(service);
    }

    @Test
    void 항목_생성에_제목이_없으면_400() throws Exception {
        request("""
                {"judgeType":"BINARY","optionA":"짜장면","optionB":"짬뽕","scope":"ITEM","side":"A"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("title"));
        verifyNoInteractions(service);
    }

    @Test
    void 항목_생성의_side가_판결_방식과_다르면_400() throws Exception {
        request("""
                {"title":"점심 메뉴","judgeType":"BINARY","optionA":"짜장면","optionB":"짬뽕","scope":"ITEM","side":"COMMON"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("side"));
        verifyNoInteractions(service);
    }

    @Test
    void 같은_쪽_기존_이유가_3개면_400() throws Exception {
        request("""
                {"title":"점심 메뉴","judgeType":"BINARY","optionA":"짜장면","optionB":"짬뽕","scope":"ITEM","side":"A",
                 "existingReasonOptions":[{"side":"A","body":"1"},{"side":"A","body":"2"},{"side":"A","body":"3"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("existingReasonOptions"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "COMMON"})
    void 정도형_항목_생성은_쪽이_있는_이유와_없는_기존_이유를_모두_받는다(String side) throws Exception {
        when(service.suggest(anyLong(), any())).thenReturn(new ReasonSuggestionResponse(null, List.of(), 12));

        request("""
                {"title":"점심 메뉴","judgeType":"SCALE","optionA":"짜장면","optionB":"짬뽕","scope":"ITEM","side":"%s",
                 "existingReasonOptions":[{"side":"A","body":"1"},{"side":"B","body":"2"},{"side":"COMMON","body":"3"}]}""".formatted(side)).andExpect(status().isOk());
    }

    @Test
    void 정도형도_기존_이유가_모두_5개를_넘으면_400() throws Exception {
        request("""
                {"title":"점심 메뉴","judgeType":"SCALE","optionA":"짜장면","optionB":"짬뽕","scope":"ITEM","side":"A",
                 "existingReasonOptions":[{"side":"B","body":"1"},{"side":"B","body":"2"},{"side":"B","body":"3"},
                 {"side":"COMMON","body":"4"},{"side":"COMMON","body":"5"},{"side":"COMMON","body":"6"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("existingReasonOptions"));
        verifyNoInteractions(service);
    }

    private ResultActions request(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/ai/reason-suggestions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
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
