package com.swyp.vs.member.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.config.JwtProperties;
import com.swyp.vs.auth.controller.LoginUserArgumentResolver;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.dto.request.ChangeProfileImageRequest;
import com.swyp.vs.member.dto.response.ChangeProfileImageResponse;
import com.swyp.vs.member.dto.response.IssueNicknameCandidateResponse;
import com.swyp.vs.member.dto.response.MemberProfileResponse;
import com.swyp.vs.member.dto.response.MyPollCountResponse;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.service.MemberService;
import com.swyp.vs.member.service.NicknameService;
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
    private WithdrawalService withdrawals;

    @Mock
    private MemberService memberService;

    private MockMvc mockMvc;
    private JwtAccessTokenIssuer accessTokens;
    private String authorization;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        String secret = Base64.getEncoder().encodeToString(new byte[32]);

        accessTokens =
                new JwtAccessTokenIssuer(new JwtProperties(secret, "test-issuer", Duration.ofMinutes(30)), clock);

        AuthProperties properties = new AuthProperties(
                URI.create(ORIGIN),
                Duration.ofMinutes(10),
                Duration.ofDays(14),
                new AuthProperties.AgreementVersions("v1", "v1", "v1"));

        var resolver = new LoginUserArgumentResolver(
                accessTokens, members, withdrawals, properties, org.mockito.Mockito.mock(AttendanceRecorder.class));

        mockMvc = MockMvcBuilders.standaloneSetup(new MemberController(nicknameService, memberService))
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
    void 닉네임_후보를_정상적으로_발급하면_200을_반환한다() throws Exception {

        // given
        로그인한_회원이다();

        when(nicknameService.issueNicknameCandidate()).thenReturn(IssueNicknameCandidateResponse.from("공정한 수달"));

        // when & then
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("공정한 수달"))
                .andExpect(jsonPath("$.data.nicknameId").doesNotExist());
    }

    @Test
    void 인증_헤더가_없으면_401을_반환한다() throws Exception {

        mockMvc.perform(get(URL).header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 유효하지_않은_토큰이면_401을_반환한다() throws Exception {

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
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
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_ACCESS_TOKEN_EXPIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 존재하지_않는_회원이면_401을_반환한다() throws Exception {

        when(members.existsById(MEMBER_ID)).thenReturn(false);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(nicknameService);
    }

    @Test
    void 탈퇴_처리중인_회원이면_401을_반환한다() throws Exception {

        when(members.existsById(MEMBER_ID)).thenReturn(true);

        when(withdrawals.isWithdrawalRequested(MEMBER_ID)).thenReturn(true);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization)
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

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_CANDIDATES_EXHAUSTED"));
    }

    @Test
    void 후보_발급_중_일시적인_오류가_발생하면_503을_반환한다() throws Exception {

        로그인한_회원이다();

        when(nicknameService.issueNicknameCandidate())
                .thenThrow(new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE"));
    }

    @Test
    void 내_정보를_정상적으로_조회하면_200을_반환한다() throws Exception {
        로그인한_회원이다();

        MemberProfileResponse response = new MemberProfileResponse("공정한 햄스터", 3, 4, "노련한 배심원", 837, "명판관", 463);

        when(memberService.getMyProfile(MEMBER_ID)).thenReturn(response);

        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("공정한 햄스터"))
                .andExpect(jsonPath("$.data.imgProfile").value(3))
                .andExpect(jsonPath("$.data.level").value(4))
                .andExpect(jsonPath("$.data.levelName").value("노련한 배심원"))
                .andExpect(jsonPath("$.data.totalPoints").value(837))
                .andExpect(jsonPath("$.data.nextLevelName").value("명판관"))
                .andExpect(jsonPath("$.data.pointsToNextLevel").value(463));

        verify(memberService).getMyProfile(MEMBER_ID);
    }

    @Test
    void 최고_레벨이면_다음_레벨_필드를_null로_반환한다() throws Exception {

        로그인한_회원이다();

        MemberProfileResponse response = new MemberProfileResponse("명예로운 판사", 3, 7, "명판관", 5_000, null, null);

        when(memberService.getMyProfile(MEMBER_ID)).thenReturn(response);

        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imgProfile").value(3))
                .andExpect(jsonPath("$.data.level").value(7))
                .andExpect(jsonPath("$.data.nextLevelName").doesNotExist())
                .andExpect(jsonPath("$.data.pointsToNextLevel").doesNotExist());
    }

    @Test
    void 내가_작성한_공개_사연_개수를_정상적으로_조회하면_200을_반환한다() throws Exception {

        로그인한_회원이다();

        when(memberService.getMyPollCount(MEMBER_ID)).thenReturn(new MyPollCountResponse(3));

        mockMvc.perform(get("/api/v1/members/me/poll-counts").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pollCount").value(3));

        verify(memberService).getMyPollCount(MEMBER_ID);
    }

    @Test
    void 내가_작성한_사연_개수_조회에_인증이_없으면_401을_반환한다() throws Exception {

        mockMvc.perform(get("/api/v1/members/me/poll-counts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));

        verifyNoInteractions(memberService);
    }

    @Test
    void 내가_작성한_사연_개수_조회는_Origin_없이_호출할_수_있다() throws Exception {

        로그인한_회원이다();

        when(memberService.getMyPollCount(MEMBER_ID)).thenReturn(new MyPollCountResponse(3));

        mockMvc.perform(get("/api/v1/members/me/poll-counts").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk());
    }

    @Test
    void 프로필_이미지를_변경하면_200을_반환한다() throws Exception {
        로그인한_회원이다();

        when(memberService.changeProfileImage(eq(MEMBER_ID), any(ChangeProfileImageRequest.class)))
                .thenReturn(new ChangeProfileImageResponse(9));

        mockMvc.perform(patch("/api/v1/members/me")
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                              "img_profile": 9
                            }
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imgProfile").value(9));
    }

    @Test
    void 프로필_이미지_ID가_범위를_벗어나면_400을_반환한다() throws Exception {
        로그인한_회원이다();

        mockMvc.perform(patch("/api/v1/members/me")
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                              "img_profile": 10
                            }
                            """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(memberService);
    }
}
