package com.swyp.vs.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.exception.GlobalExceptionHandler;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class RateLimitInterceptorTest {

    @Test
    void 허용량을_넘으면_429와_Retry_After를_돌려준다() throws Exception {
        MockMvc mockMvc = mockMvc(true);

        mockMvc.perform(get("/limited")).andExpect(status().isOk());
        mockMvc.perform(get("/limited")).andExpect(status().isOk());
        mockMvc.perform(get("/limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("COMMON_RATE_LIMITED"));
    }

    @Test
    void 클라이언트_주소마다_따로_센다() throws Exception {
        MockMvc mockMvc = mockMvc(true);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/limited").with(request -> {
                request.setRemoteAddr("10.0.0.1");
                return request;
            }));
        }

        mockMvc.perform(get("/limited").with(request -> {
                    request.setRemoteAddr("10.0.0.2");
                    return request;
                }))
                .andExpect(status().isOk());
    }

    @Test
    void 어노테이션이_없는_메서드는_제한하지_않는다() throws Exception {
        MockMvc mockMvc = mockMvc(true);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/free")).andExpect(status().isOk());
        }
    }

    @Test
    void 꺼져_있으면_제한하지_않는다() throws Exception {
        MockMvc mockMvc = mockMvc(false);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/limited")).andExpect(status().isOk());
        }
    }

    @Test
    void 버킷을_지우는_시간보다_긴_기간은_설정할_수_없다() {
        assertThatThrownBy(() -> new RateLimitProperties.Rule(1, Duration.ofHours(2)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static MockMvc mockMvc(boolean enabled) {
        var properties = new RateLimitProperties(
                enabled, Map.of("test", new RateLimitProperties.Rule(2, Duration.ofMinutes(1))));
        return MockMvcBuilders.standaloneSetup(new TestController())
                .addInterceptors(new RateLimitInterceptor(properties))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @RestController
    static class TestController {

        @GetMapping("/limited")
        @RateLimited("test")
        String limited() {
            return "ok";
        }

        @GetMapping("/free")
        String free() {
            return "ok";
        }
    }
}
