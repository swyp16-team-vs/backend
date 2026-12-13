package com.swyp.vs.member.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.controller.LoginUserArgumentResolver;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkService;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.dto.response.IssueNicknameCandidateResponse;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.service.NicknameService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class MemberControllerTest {

    private static final String URL = "/api/v1/members/me/nickname-candidates";

    private static final String ORIGIN = "https://app.example.com";

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    private static final long MEMBER_ID = 1L;
    private static final long DEVICE_ID = 10L;

    @Mock
    private NicknameService nicknameService;

    @Mock
    private MemberQuery members;

    @Mock
    private KakaoUnlinkService withdrawals;

    private MockMvc mockMvc;
    private JwtAccessTokenIssuer accessTokens;
    private String authorization;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        String secret = Base64.getEncoder().encodeToString(new byte[32]);

        accessTokens = new JwtAccessTokenIssuer(secret, "test-issuer", Duration.ofMinutes(30), clock);

        AuthProperties properties = new AuthProperties(
                URI.create(ORIGIN),
                Duration.ofMinutes(10),
                Duration.ofDays(14),
                new AuthProperties.AgreementVersions("v1", "v1", "v1"));

        var resolver = new LoginUserArgumentResolver(accessTokens, members, withdrawals, properties);

        mockMvc = MockMvcBuilders.standaloneSetup(new MemberController(nicknameService))
                .setCustomArgumentResolvers(resolver)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        authorization = "Bearer " + accessTokens.issue(MEMBER_ID, DEVICE_ID, NOW);
    }

    private void 로그인한_회원이다() {
        when(members.existsById(MEMBER_ID)).thenReturn(true);

        when(withdrawals.isWithdrawalRequested(MEMBER_ID)).thenReturn(false);
    }

    @Test
    void 닉네임_후보를_정상적으로_발급하면_201을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        when(nicknameService.issueNicknameCandidate()).thenReturn(IssueNicknameCandidateResponse.from("공정한 수달"));

        // when & then
        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.nickname").value("공정한 수달"))
                .andExpect(jsonPath("$.data.nicknameId").doesNotExist());
    }

    @Test
    void 인증_헤더가_없으면_401을_반환한다() throws Exception {

        mockMvc.perform(post(URL).header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 유효하지_않은_토큰이면_401을_반환한다() throws Exception {

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 만료된_액세스_토큰이면_401을_반환한다() throws Exception {

        // given
        String expiredToken = accessTokens.issue(MEMBER_ID, DEVICE_ID, NOW.minus(Duration.ofHours(1)));

        // when & then
        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_ACCESS_TOKEN_EXPIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 존재하지_않는_회원이면_401을_반환한다() throws Exception {

        when(members.existsById(MEMBER_ID)).thenReturn(false);

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 탈퇴_처리중인_회원이면_401을_반환한다() throws Exception {

        when(members.existsById(MEMBER_ID)).thenReturn(true);

        when(withdrawals.isWithdrawalRequested(MEMBER_ID)).thenReturn(true);

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 발급_가능한_닉네임이_없으면_409를_반환한다() throws Exception {

        로그인한_회원이다();

        when(nicknameService.issueNicknameCandidate())
                .thenThrow(new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CANDIDATES_EXHAUSTED));

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_CANDIDATES_EXHAUSTED"));
    }

    @Test
    void 후보_발급_중_일시적인_오류가_발생하면_503을_반환한다() throws Exception {

        로그인한_회원이다();

        when(nicknameService.issueNicknameCandidate())
                .thenThrow(new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE));

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE"));
    }
}
