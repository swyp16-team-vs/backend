package com.swyp.vs.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.service.VisitorDevices;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class KakaoLoginVisitorIntegrationTest {
    // 쿠키 신규 가입과 기존 값 재사용 모두, 응답 쿠키의 해시가 로그인 시도에 저장되는지
    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate db;

    @Autowired
    private VisitorDevices visitors;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 로그인_시도에_응답_쿠키의_방문자_해시를_저장한다(boolean hasCookie) throws Exception {
        var request = get("/api/v1/auth/kakao/start");
        String existing = UUID.randomUUID().toString();
        if (hasCookie) {
            visitors.findOrCreate(existing);
            request.cookie(new Cookie("visitor_id", existing));
        }

        var response = mvc.perform(request)
                .andExpect(status().is3xxRedirection())
                .andReturn()
                .getResponse();
        var cookie = response.getCookie("visitor_id");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).isNotBlank();
        if (hasCookie) {
            assertThat(cookie.getValue()).isEqualTo(existing);
        }
        String state = UriComponentsBuilder.fromUriString(response.getRedirectedUrl())
                .build()
                .getQueryParams()
                .getFirst("state");
        assertThat(state).isNotBlank();
        assertThat(db.queryForObject("""
                        SELECT COUNT(*) FROM oauth_login_attempts
                        WHERE state_hash=SHA2(?,256) AND visitor_cookie_digest=UNHEX(SHA2(?,256))
                        """, Integer.class, state, cookie.getValue()))
                .isOne();
    }
}
