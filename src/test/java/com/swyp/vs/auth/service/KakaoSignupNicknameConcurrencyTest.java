package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.dto.request.KakaoSignupRequest;
import com.swyp.vs.auth.service.oauth.KakaoClient;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.service.NicknameGenerator;
import com.swyp.vs.member.service.NicknameService;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.util.UriComponentsBuilder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class KakaoSignupNicknameConcurrencyTest {

    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberQuery memberQuery;

    @Autowired
    KakaoAuthService auth;

    @Autowired
    NicknameService nicknameService;

    @MockitoSpyBean
    NicknameGenerator nicknameGenerator;

    @MockitoBean
    KakaoClient kakaoLogin;

    @BeforeEach
    @AfterEach
    void cleanDatabase() {
        DatabaseCleaner.clean(db);
    }

    @Test
    void 가입_첫_후보를_기존_회원이_선점하면_다른_닉네임으로_한_번만_가입한다() throws Exception {
        String first = "공정한 수달";
        String second = "용감한 고양이";
        String subject = "723456789";
        String visitorId = UUID.randomUUID().toString();

        db.update("INSERT INTO device (id, visitor_cookie_digest) VALUES (1, UNHEX(SHA2('nickname-owner', 256)))");
        db.update("""
                INSERT INTO `member` (id, kakao_subject, nickname, device_id, level_id, img_profile)
                SELECT 701, 'existing-owner', '다정한 펭귄', 1, id, 1 FROM `level` WHERE level_number = 1
                """);
        when(kakaoLogin.authorizationUri(anyString()))
                .thenAnswer(invocation ->
                        URI.create("https://example.test/oauth?state=" + invocation.getArgument(0, String.class)));
        when(kakaoLogin.exchangeCodeForSubject("nickname-race")).thenReturn(subject);
        String token = issueSignupToken(visitorId, "nickname-race");
        var request = new KakaoSignupRequest(
                List.of(
                        new KakaoSignupRequest.Agreement("MINIMUM_AGE", "v1", true),
                        new KakaoSignupRequest.Agreement("TERMS", "v1", true),
                        new KakaoSignupRequest.Agreement("PRIVACY", "v1", true)),
                null);

        var candidateSelected = new CountDownLatch(1);
        var changeCommitted = new CountDownLatch(1);
        doAnswer(invocation -> {
                    candidateSelected.countDown();
                    assertThat(changeCommitted.await(10, TimeUnit.SECONDS)).isTrue();
                    return Optional.of(first);
                })
                .doReturn(Optional.of(second))
                .when(nicknameGenerator)
                .findAvailable();

        try (var pool = Executors.newSingleThreadExecutor()) {
            var signup = pool.submit(() -> auth.signup(token, visitorId, request));
            try {
                assertThat(candidateSelected.await(10, TimeUnit.SECONDS)).isTrue();
                assertThat(nicknameService
                                .changeNickname(701, new ChangeNicknameRequest(first))
                                .nickname())
                        .isEqualTo(first);
            } finally {
                changeCommitted.countDown();
            }
            var result = signup.get(20, TimeUnit.SECONDS);
            assertThat(result.body().nickname()).isEqualTo(second);
            assertThat(result.refreshToken()).isNotBlank();
        }

        verify(nicknameGenerator, times(2)).findAvailable();
        assertThat(memberQuery
                        .findByKakaoSubject("existing-owner")
                        .orElseThrow()
                        .nickname())
                .isEqualTo(first);
        var registered = memberQuery.findByKakaoSubject(subject).orElseThrow();
        assertThat(registered.nickname()).isEqualTo(second);
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM refresh_token WHERE member_id = ?", Long.class, registered.id()))
                .isOne();
    }

    private String issueSignupToken(String visitorId, String authorizationCode) {
        URI location = auth.start("/", null, visitorId);
        String state =
                UriComponentsBuilder.fromUri(location).build().getQueryParams().getFirst("state");

        var callback = auth.callback(state, authorizationCode, null, visitorId);
        assertThat(callback.cookieName()).isEqualTo("kakao_signup");
        assertThat(callback.cookieValue()).isNotBlank();
        return callback.cookieValue();
    }
}
