package com.swyp.vs.reward.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.dto.response.ClaimedToastsResponse;
import com.swyp.vs.reward.dto.response.MyBadgesResponse;
import com.swyp.vs.reward.dto.response.MyBadgesResponse.BadgeItem;
import com.swyp.vs.reward.service.BadgeService;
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
class BadgeControllerTest {

    private static final String URL = "/api/v1/rewards/me/badges";

    @Mock
    private BadgeService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new BadgeController(service))
                .setCustomArgumentResolvers(new MemberOne())
                .build();
    }

    @Test
    void 목록은_잠금_뱃지에_이름과_설명_필드를_넣지_않는다() throws Exception {
        when(service.getMyBadges(1L))
                .thenReturn(MyBadgesResponse.of(List.of(
                        new BadgeItem(1, "시작", "EARNED", true, false, "첫 판결", "첫 판결을 내렸어요.", null),
                        new BadgeItem(2, "시작", "LOCKED", false, false, null, null, "이번엔 내가 물어볼 차례"))));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.earnedCount").value(1))
                .andExpect(jsonPath("$.data.unseenCount").value(1))
                .andExpect(jsonPath("$.data.badges[0].badgeId").value(1))
                .andExpect(jsonPath("$.data.badges[0].isEarned").value(true))
                .andExpect(jsonPath("$.data.badges[0].hint").doesNotExist())
                .andExpect(jsonPath("$.data.badges[1].status").value("LOCKED"))
                .andExpect(jsonPath("$.data.badges[1].name").doesNotExist())
                .andExpect(jsonPath("$.data.badges[1].description").doesNotExist())
                .andExpect(jsonPath("$.data.badges[1].hint").value("이번엔 내가 물어볼 차례"));
    }

    @Test
    void 확인_처리는_본문_없이_204를_돌려준다() throws Exception {
        mockMvc.perform(post(URL + "/seen"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(service).markAllSeen(1L);
    }

    @Test
    void 토스트_수령은_이번에_받은_뱃지를_돌려준다() throws Exception {
        when(service.claimToasts(1L)).thenReturn(new ClaimedToastsResponse(List.of(new UnlockedBadge(12, "몰입 배심원"))));

        mockMvc.perform(post(URL + "/toasts/claim"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.badges[0].badgeId").value(12))
                .andExpect(jsonPath("$.data.badges[0].name").value("몰입 배심원"));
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
