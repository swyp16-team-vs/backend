package com.swyp.vs.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.config.JwtProperties;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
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
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

@ExtendWith(MockitoExtension.class)
class LoginUserArgumentResolverAttendanceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");
    private static final long MEMBER_ID = 1L;
    private static final long DEVICE_ID = 10L;

    @Mock
    private MemberQuery members;

    @Mock
    private WithdrawalService withdrawals;

    @Mock
    private AttendanceRecorder attendances;

    private LoginUserArgumentResolver resolver;
    private ServletWebRequest request;

    @BeforeEach
    void setUp() {
        var accessTokens = new JwtAccessTokenIssuer(
                new JwtProperties(
                        Base64.getEncoder().encodeToString(new byte[32]), "test-issuer", Duration.ofMinutes(30)),
                Clock.fixed(NOW, ZoneOffset.UTC));
        var properties = new AuthProperties(
                URI.create("https://app.example.com"),
                Duration.ofMinutes(10),
                Duration.ofDays(14),
                new AuthProperties.AgreementVersions("v1", "v1", "v1"));
        resolver = new LoginUserArgumentResolver(accessTokens, members, withdrawals, properties, attendances);

        var servletRequest = new MockHttpServletRequest();
        servletRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokens.issue(MEMBER_ID, DEVICE_ID, NOW));
        request = new ServletWebRequest(servletRequest);

        given(members.existsById(MEMBER_ID)).willReturn(true);
    }

    @Test
    void 인증에_성공하면_오늘_출석을_처리한다() throws Exception {
        AuthenticatedMember member = resolver.resolveArgument(loginUserParameter(), null, request, null);

        assertThat(member).isEqualTo(new AuthenticatedMember(MEMBER_ID, DEVICE_ID));
        verify(attendances).attendToday(MEMBER_ID, DEVICE_ID);
    }

    @Test
    void 출석_처리가_실패해도_인증된_요청은_계속된다() throws Exception {
        willThrow(new IllegalStateException("db down")).given(attendances).attendToday(anyLong(), anyLong());

        AuthenticatedMember member = resolver.resolveArgument(loginUserParameter(), null, request, null);

        assertThat(member).isEqualTo(new AuthenticatedMember(MEMBER_ID, DEVICE_ID));
    }

    private MethodParameter loginUserParameter() throws NoSuchMethodException {
        return new MethodParameter(Handler.class.getDeclaredMethod("handle", AuthenticatedMember.class), 0);
    }

    static class Handler {
        void handle(@LoginUser AuthenticatedMember member) {}
    }
}
