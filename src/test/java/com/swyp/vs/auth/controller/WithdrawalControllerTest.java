package com.swyp.vs.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.config.JwtProperties;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.service.WithdrawalProcessor;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.reward.AttendanceRecorder;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// withdrawal controller가 조건에 따라 202.204.400.401.403.503 을 구분한다.
@ExtendWith(MockitoExtension.class)
class WithdrawalControllerTest {

    private static final String URL = "/api/v1/members/me";

    private static final String ORIGIN = "https://app.example.com";

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    private static final long MEMBER_ID = 1L;
    private static final long DEVICE_ID = 10L;

    private static final String VALID_BODY = """
            {
                "confirmation": "탈퇴"
            }
            """;

    @Mock
    private WithdrawalService withdrawals;

    @Mock
    private WithdrawalProcessor processor;

    @Mock
    private MemberQuery members;

    private MockMvc mockMvc;
    private String authorization;

    @BeforeEach
    void setUp() {

        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        String secret = Base64.getEncoder().encodeToString(new byte[32]);

        var accessTokens =
                new JwtAccessTokenIssuer(new JwtProperties(secret, "test-issuer", Duration.ofMinutes(30)), clock);

        AuthProperties properties = new AuthProperties(
                URI.create(ORIGIN),
                Duration.ofMinutes(10),
                Duration.ofDays(14),
                new AuthProperties.AgreementVersions("v1", "v1", "v1"));

        var resolver = new LoginUserArgumentResolver(
                accessTokens, members, withdrawals, properties, org.mockito.Mockito.mock(AttendanceRecorder.class));

        mockMvc = MockMvcBuilders.standaloneSetup(new WithdrawalController(withdrawals, processor))
                .setCustomArgumentResolvers(resolver)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        authorization = "Bearer " + accessTokens.issue(MEMBER_ID, DEVICE_ID, NOW);
    }

    /**
     * 정상적으로 로그인한 회원을 준비한다.
     */
    private void 로그인한_회원이다() {

        when(members.existsById(MEMBER_ID)).thenReturn(true);

        when(withdrawals.isWithdrawalRequested(MEMBER_ID)).thenReturn(false);
    }

    /**
     * 인증 헤더와 정상 Origin을 포함한 탈퇴 요청을 생성한다.
     */
    private MockHttpServletRequestBuilder 탈퇴_요청() {

        return delete(URL)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON);
    }

    /**
     * Refresh Token과 카카오 가입 대기 쿠키가
     * 기존 경로에서 모두 만료되는지 확인한다.
     */
    private ResultMatcher 인증_쿠키가_만료된다() {

        return result -> {
            var cookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);

            assertThat(cookies).hasSize(2);

            assertThat(cookies).anySatisfy(cookie -> {
                assertThat(cookie).startsWith("refresh_token=;");
                assertThat(cookie).contains("Path=/api/v1/auth;");
                assertThat(cookie).contains("Max-Age=0");
                assertThat(cookie).contains("HttpOnly");
                assertThat(cookie).contains("Secure");
                assertThat(cookie).contains("SameSite=Lax");
            });

            assertThat(cookies).anySatisfy(cookie -> {
                assertThat(cookie).startsWith("kakao_signup=;");
                assertThat(cookie).contains("Path=/;");
                assertThat(cookie).contains("Max-Age=0");
                assertThat(cookie).contains("HttpOnly");
                assertThat(cookie).contains("Secure");
                assertThat(cookie).contains("SameSite=Lax");
            });
        };
    }

    @Test
    void 회원_탈퇴에_성공하면_204를_반환하고_인증_쿠키를_만료한다() throws Exception {

        // given
        로그인한_회원이다();

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(인증_쿠키가_만료된다());

        // 탈퇴 접수 이후에 후속 처리가 실행되어야 한다.
        var order = inOrder(withdrawals, processor);

        order.verify(withdrawals).requestWithdrawal(MEMBER_ID);
        order.verify(processor).process(MEMBER_ID);
    }

    @Test
    void 탈퇴_확인_문구가_일치하지_않으면_400을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        String body = """
                {
                    "confirmation": "탈퇴합니다"
                }
                """;

        // when & then
        mockMvc.perform(탈퇴_요청().content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWAL_CONFIRMATION_INVALID"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }

    @Test
    void 탈퇴_요청_본문이_없으면_400을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        // when & then
        mockMvc.perform(탈퇴_요청())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWAL_CONFIRMATION_INVALID"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }

    @Test
    void 탈퇴_접수에_실패하면_503을_반환하고_인증_쿠키를_유지한다() throws Exception {

        // given
        로그인한_회원이다();

        doThrow(new IllegalStateException("탈퇴 접수 DB 장애")).when(withdrawals).requestWithdrawal(MEMBER_ID);

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWAL_UNAVAILABLE"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals).requestWithdrawal(MEMBER_ID);

        // 접수에 실패했으므로 후속 처리를 실행하면 안 된다.
        verifyNoInteractions(processor);
    }

    @Test
    void 탈퇴_접수_후_처리에_실패하면_202를_반환하고_인증_쿠키를_만료한다() throws Exception {

        // given
        로그인한_회원이다();

        doThrow(new IllegalStateException("카카오 연결 해제 실패")).when(processor).process(MEMBER_ID);

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""))
                .andExpect(인증_쿠키가_만료된다());

        var order = inOrder(withdrawals, processor);

        order.verify(withdrawals).requestWithdrawal(MEMBER_ID);
        order.verify(processor).process(MEMBER_ID);
    }

    @Test
    void 탈퇴_접수_중_비즈니스_예외가_발생하면_기존_예외를_유지한다() throws Exception {

        // given
        로그인한_회원이다();

        doThrow(new BusinessException(AuthErrorCode.AUTH_REQUIRED))
                .when(withdrawals)
                .requestWithdrawal(MEMBER_ID);

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals).requestWithdrawal(MEMBER_ID);
        verifyNoInteractions(processor);
    }

    @Test
    void 인증_헤더가_없으면_401을_반환한다() throws Exception {

        // when & then
        mockMvc.perform(delete(URL)
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verifyNoInteractions(members, withdrawals, processor);
    }

    @Test
    void 허용되지_않은_Origin이면_403을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        // when & then
        mockMvc.perform(delete(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, "https://invalid.example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_ORIGIN"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }

    @Test
    void Origin이_없으면_403을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        // when & then
        mockMvc.perform(delete(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_ORIGIN"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }

    @Test
    void 이미_탈퇴가_접수된_회원이면_401을_반환한다() throws Exception {

        // given
        when(members.existsById(MEMBER_ID)).thenReturn(true);

        when(withdrawals.isWithdrawalRequested(MEMBER_ID)).thenReturn(true);

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }

    @Test
    void 이미_삭제된_회원이면_401을_반환한다() throws Exception {

        // given
        when(members.existsById(MEMBER_ID)).thenReturn(false);

        // when & then
        mockMvc.perform(탈퇴_요청().content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        verify(withdrawals, never()).isWithdrawalRequested(anyLong());
        verify(withdrawals, never()).requestWithdrawal(anyLong());
        verifyNoInteractions(processor);
    }
}
