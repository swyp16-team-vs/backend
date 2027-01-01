package com.swyp.vs.common.ratelimit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.controller.KakaoAuthController;
import com.swyp.vs.auth.filter.VisitorIdFilter;
import com.swyp.vs.auth.service.KakaoAuthService;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.vote.controller.VoteController;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 로그인과 투표 API에 요청 제한이 걸려 있고, 제한 응답이 각 화면에 맞는지 확인한다. */
class RateLimitedEndpointTest {

    private final KakaoAuthService auth = mock(KakaoAuthService.class);

    @Test
    void 로그인_시작이_제한되면_로그인_페이지로_돌려보낸다() throws Exception {
        given(auth.start(any(), any(), any())).willReturn(URI.create("https://kauth.kakao.com/oauth/authorize"));
        MockMvc mvc = mockMvc(kakaoController(), "login");
        var start = get("/api/v1/auth/kakao/start").requestAttr(VisitorIdFilter.LOGIN_VISITOR_ID, "visitor");

        mvc.perform(start).andExpect(redirectedUrl("https://kauth.kakao.com/oauth/authorize"));
        mvc.perform(start)
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("https://app.example.com/login?error=COMMON_RATE_LIMITED"));
    }

    @Test
    void 가입이_제한되면_429를_돌려준다() throws Exception {
        MockMvc mvc = mockMvc(kakaoController(), "login");
        // 본문을 읽기 전에 세므로 잘못된 요청도 횟수에 들어간다.
        var signup = post("/api/v1/auth/kakao/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{");

        mvc.perform(signup).andExpect(status().isBadRequest());
        mvc.perform(signup)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("COMMON_RATE_LIMITED"));
    }

    @Test
    void 투표가_제한되면_429를_돌려준다() throws Exception {
        MockMvc mvc = mockMvc(new VoteController(mock(VoteSubmissionService.class)), "vote");
        var vote = post("/api/v1/polls/slug/votes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{");

        mvc.perform(vote).andExpect(status().isBadRequest());
        mvc.perform(vote)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("COMMON_RATE_LIMITED"));
    }

    private KakaoAuthController kakaoController() {
        var settings = new AuthProperties(
                URI.create("https://app.example.com"), Duration.ofMinutes(10), Duration.ofDays(14), null);
        return new KakaoAuthController(auth, settings);
    }

    private static MockMvc mockMvc(Object controller, String rule) {
        var properties =
                new RateLimitProperties(true, Map.of(rule, new RateLimitProperties.Rule(1, Duration.ofMinutes(1))));
        return MockMvcBuilders.standaloneSetup(controller)
                .addInterceptors(new RateLimitInterceptor(properties))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }
}
