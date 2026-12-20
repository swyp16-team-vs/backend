package com.swyp.vs.reward.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Item;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Toast;
import com.swyp.vs.reward.service.PointToastService;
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

/** 토큰 검증은 auth의 테스트가 다루므로 여기서는 회원 1을 주입한다. */
@ExtendWith(MockitoExtension.class)
class PointControllerTest {

    private static final String URL = "/api/v1/rewards/me/points/toasts/claim";

    @Mock
    private PointToastService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PointController(service))
                .setCustomArgumentResolvers(new MemberOne())
                .build();
    }

    @Test
    void 토스트_수령은_근거_이벤트별_토스트를_캐시_금지로_돌려준다() throws Exception {
        when(service.claimToasts(1L))
                .thenReturn(new ClaimedPointToastsResponse(
                        List.of(new Toast(7, List.of(new Item("VOTE", 5), new Item("VOTE_FULL_READ", 2))))));

        mockMvc.perform(post(URL))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.toasts[0].totalPoints").value(7))
                .andExpect(jsonPath("$.data.toasts[0].items[0].actionType").value("VOTE"))
                .andExpect(jsonPath("$.data.toasts[0].items[0].points").value(5))
                .andExpect(jsonPath("$.data.toasts[0].items[1].actionType").value("VOTE_FULL_READ"));
    }

    @Test
    void 수령할_토스트가_없으면_빈_배열을_돌려준다() throws Exception {
        when(service.claimToasts(1L)).thenReturn(new ClaimedPointToastsResponse(List.of()));

        mockMvc.perform(post(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.toasts").isEmpty());
    }

    private static final class MemberOne implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(LoginUser.class);
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer mavContainer,
                NativeWebRequest webRequest,
                WebDataBinderFactory binderFactory) {
            return new AuthenticatedMember(1L, 7L);
        }
    }
}
