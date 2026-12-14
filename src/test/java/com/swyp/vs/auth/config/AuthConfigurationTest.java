package com.swyp.vs.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.auth.service.oauth.KakaoDisconnectClient;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkRequestValidator;
import com.swyp.vs.member.MemberQuery;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

class AuthConfigurationTest {

    private static final String VALID_SECRET =
        Base64.getEncoder().encodeToString(new byte[32]);

    private static final String SHORT_SECRET =
        Base64.getEncoder().encodeToString(new byte[31]);

    /**
     * 정상적인 테스트 환경변수를 준비한다.
     * 실제 카카오 인증 정보는 사용하지 않는다.
     */
    private Map<String, Object> validEnvironment() {

        Map<String, Object> env = new HashMap<>();

        // Auth
        env.put("AUTH_FRONTEND_ORIGIN", "https://app.example.com");
        env.put("AUTH_SIGNUP_TTL", "PT10M");
        env.put("AUTH_REFRESH_TTL", "P14D");

        // 약관
        env.put("AUTH_MINIMUM_AGE_VERSION", "v1");
        env.put("AUTH_TERMS_VERSION", "v1");
        env.put("AUTH_PRIVACY_VERSION", "v1");

        // JWT
        env.put("JWT_SECRET", VALID_SECRET);
        env.put("JWT_ISSUER", "test-issuer");
        env.put("JWT_ACCESS_TTL", "PT15M");

        // Kakao
        env.put("KAKAO_CLIENT_ID", "test-client-id");
        env.put("KAKAO_CLIENT_SECRET", "test-client-secret");
        env.put("KAKAO_REDIRECT_URI",
            "https://api.example.com/api/v1/auth/kakao/callback");
        env.put("KAKAO_STATE_TTL", "PT5M");
        env.put("KAKAO_APP_ID", "123456");
        env.put("KAKAO_PRIMARY_ADMIN_KEY", "test-admin-key");
        env.put("KAKAO_WITHDRAWAL_DIGEST_SECRET", VALID_SECRET);
        env.put("KAKAO_UNLINK_INBOX_TYPE", "mysql");

        return env;
    }

    /**
     * 실제 application.yaml을 읽어 인증 설정만 초기화한다.
     * 로컬 시스템 환경변수가 테스트 결과에 영향을 주지 않도록 분리한다.
     */
    private ApplicationContextRunner contextRunner(Map<String, Object> env) {

        return new ApplicationContextRunner()
            .withInitializer(context -> {

                var environment = context.getEnvironment();
                var sources = environment.getPropertySources();

                sources.remove(
                    StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);

                sources.remove(
                    StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);

                var yaml = new YamlPropertiesFactoryBean();

                yaml.setResources(
                    new ClassPathResource("application.yaml"));

                var properties = Objects.requireNonNull(yaml.getObject());

                sources.addLast(
                    new PropertiesPropertySource(
                        "applicationYaml", properties));

                sources.addFirst(
                    new MapPropertySource("testEnvironment", env));

                context.getBeanFactory().setConversionService(
                    new ApplicationConversionService());
            })
            .withUserConfiguration(AuthTestConfiguration.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(
                OauthLoginAttemptRepository.class,
                () -> mock(OauthLoginAttemptRepository.class))
            .withBean(
                RefreshTokenRepository.class,
                () -> mock(RefreshTokenRepository.class))
            .withBean(
                WithdrawalGuardRepository.class,
                () -> mock(WithdrawalGuardRepository.class))
            .withBean(
                MemberQuery.class,
                () -> mock(MemberQuery.class));
    }

    /**
     * 인증 환경변수 검증에 필요한 실제 Bean만 등록한다.
     */
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({
        AuthProperties.class,
        KakaoAuthProperties.class
    })
    @Import({
        JwtAccessTokenIssuer.class,
        WithdrawalService.class,
        KakaoDisconnectClient.class,
        KakaoUnlinkRequestValidator.class
    })
    static class AuthTestConfiguration {}

    /**
     * 특정 환경변수를 변경하고 서버 초기화 실패 여부와
     * 실패 원인에 해당 환경변수 이름이 포함되는지 확인한다.
     */
    private void 설정_오류를_검증한다(String name, String value) {

        var env = validEnvironment();

        env.put(name, value);

        contextRunner(env).run(context -> {

            assertThat(context).hasFailed();

            assertThat(context.getStartupFailure())
                .hasStackTraceContaining(name);
        });
    }

    // ============================================================
    // 정상 설정
    // ============================================================

    @Test
    void 필수_환경변수가_정상적이면_인증_설정이_초기화된다() {

        contextRunner(validEnvironment()).run(context -> {

            assertThat(context).hasNotFailed();

            assertThat(context).hasSingleBean(AuthProperties.class);
            assertThat(context).hasSingleBean(KakaoAuthProperties.class);
            assertThat(context).hasSingleBean(JwtAccessTokenIssuer.class);
            assertThat(context).hasSingleBean(WithdrawalService.class);
            assertThat(context).hasSingleBean(KakaoDisconnectClient.class);
            assertThat(context).hasSingleBean(KakaoUnlinkRequestValidator.class);

            var auth = context.getBean(AuthProperties.class);

            assertThat(auth.frontendOrigin().toString())
                .isEqualTo("https://app.example.com");

            assertThat(auth.signupTtl())
                .isEqualTo(Duration.ofMinutes(10));

            assertThat(auth.refreshTtl())
                .isEqualTo(Duration.ofDays(14));

            var kakao = context.getBean(KakaoAuthProperties.class);

            assertThat(kakao.appId()).isEqualTo("123456");

            assertThat(kakao.stateTtl())
                .isEqualTo(Duration.ofMinutes(5));
        });
    }

    @Test
    void 유효기간_환경변수가_없으면_기본값을_사용한다() {

        // given
        var env = validEnvironment();

        env.remove("AUTH_SIGNUP_TTL");
        env.remove("AUTH_REFRESH_TTL");
        env.remove("KAKAO_STATE_TTL");
        env.remove("JWT_ACCESS_TTL");

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasNotFailed();

            var auth = context.getBean(AuthProperties.class);
            var kakao = context.getBean(KakaoAuthProperties.class);

            assertThat(auth.signupTtl())
                .isEqualTo(Duration.ofMinutes(10));

            assertThat(auth.refreshTtl())
                .isEqualTo(Duration.ofDays(14));

            assertThat(kakao.stateTtl())
                .isEqualTo(Duration.ofMinutes(5));

            assertThat(context.getEnvironment()
                .getProperty("auth.jwt.access-ttl"))
                .isEqualTo("PT15M");
        });
    }

    // ============================================================
    // Origin
    // ============================================================

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "/",
        "localhost:3000",
        "ftp://example.com",
        "https://example.com/",
        "https://example.com/login",
        "https://example.com?test=1",
        "https://example.com#fragment",
        "https://user@example.com",
        "https://example.com:0",
        "https://example.com:65536"
    })
    void 잘못된_Origin이면_초기화에_실패한다(String origin) {

        설정_오류를_검증한다("AUTH_FRONTEND_ORIGIN", origin);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://localhost:3000",
        "http://localhost:5173",
        "https://example.com",
        "https://app.example.com"
    })
    void 정상적인_Origin이면_초기화에_성공한다(String origin) {

        // given
        var env = validEnvironment();

        env.put("AUTH_FRONTEND_ORIGIN", origin);

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasNotFailed();

            assertThat(context.getBean(AuthProperties.class)
                .frontendOrigin()
                .toString())
                .isEqualTo(origin);
        });
    }

    // ============================================================
    // 토큰 유효기간
    // ============================================================

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1M"})
    void 가입_토큰_유효기간이_0_이하이면_실패한다(String ttl) {

        설정_오류를_검증한다("AUTH_SIGNUP_TTL", ttl);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1M"})
    void Refresh_Token_유효기간이_0_이하이면_실패한다(String ttl) {

        설정_오류를_검증한다("AUTH_REFRESH_TTL", ttl);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1M"})
    void Access_Token_유효기간이_0_이하이면_실패한다(String ttl) {

        설정_오류를_검증한다("JWT_ACCESS_TTL", ttl);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1M"})
    void 카카오_State_유효기간이_0_이하이면_실패한다(String ttl) {

        설정_오류를_검증한다("KAKAO_STATE_TTL", ttl);
    }

    // ============================================================
    // 약관 버전
    // ============================================================

    @ParameterizedTest
    @ValueSource(strings = {
        "AUTH_MINIMUM_AGE_VERSION",
        "AUTH_TERMS_VERSION",
        "AUTH_PRIVACY_VERSION"
    })
    void 필수_약관_버전이_비어있으면_실패한다(String name) {

        설정_오류를_검증한다(name, "");
    }

    // ============================================================
    // 카카오 인증 설정
    // ============================================================

    @ParameterizedTest
    @ValueSource(strings = {
        "KAKAO_CLIENT_ID",
        "KAKAO_APP_ID",
        "KAKAO_PRIMARY_ADMIN_KEY",
        "KAKAO_REDIRECT_URI",
        "KAKAO_WITHDRAWAL_DIGEST_SECRET"
    })
    void 카카오_필수_설정이_비어있으면_실패한다(String name) {

        설정_오류를_검증한다(name, "");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/callback",
        "ftp://example.com/callback",
        "https://",
        "https://example.com/callback#fragment",
        "https://user@example.com/callback"
    })
    void 잘못된_카카오_Redirect_URI이면_실패한다(String redirectUri) {

        설정_오류를_검증한다("KAKAO_REDIRECT_URI", redirectUri);
    }

    @Test
    void 카카오_Client_Secret이_없어도_초기화할_수_있다() {

        // given
        var env = validEnvironment();

        env.remove("KAKAO_CLIENT_SECRET");

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasNotFailed();
        });
    }

    // ============================================================
    // 탈퇴 식별값 HMAC 키
    // ============================================================

    @Test
    void 탈퇴_식별값_키가_Base64_형식이_아니면_실패한다() {

        설정_오류를_검증한다(
            "KAKAO_WITHDRAWAL_DIGEST_SECRET",
            "invalid-base64!");
    }

    @Test
    void 탈퇴_식별값_키가_32바이트_미만이면_실패한다() {

        설정_오류를_검증한다(
            "KAKAO_WITHDRAWAL_DIGEST_SECRET",
            SHORT_SECRET);
    }

    @Test
    void 탈퇴_식별값_키가_32바이트이면_성공한다() {

        // given
        var env = validEnvironment();

        env.put("KAKAO_WITHDRAWAL_DIGEST_SECRET", VALID_SECRET);

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasNotFailed();

            assertThat(context).hasSingleBean(WithdrawalService.class);
        });
    }

    // ============================================================
    // JWT
    // ============================================================

    @Test
    void JWT_Issuer가_비어있으면_실패한다() {

        설정_오류를_검증한다("JWT_ISSUER", "");
    }

    @Test
    void JWT_Secret이_비어있으면_실패한다() {

        설정_오류를_검증한다("JWT_SECRET", "");
    }

    @Test
    void JWT_Secret이_Base64_형식이_아니면_실패한다() {

        설정_오류를_검증한다("JWT_SECRET", "invalid-base64!");
    }

    @Test
    void JWT_Secret이_32바이트_미만이면_실패한다() {

        설정_오류를_검증한다("JWT_SECRET", SHORT_SECRET);
    }

    @Test
    void JWT_Secret이_32바이트이면_성공한다() {

        // given
        var env = validEnvironment();

        env.put("JWT_SECRET", VALID_SECRET);

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasNotFailed();

            assertThat(context).hasSingleBean(JwtAccessTokenIssuer.class);
        });
    }

    // ============================================================
    // 실제 환경변수 누락
    // ============================================================

    @ParameterizedTest
    @ValueSource(strings = {
        "AUTH_FRONTEND_ORIGIN",
        "AUTH_MINIMUM_AGE_VERSION",
        "AUTH_TERMS_VERSION",
        "AUTH_PRIVACY_VERSION",
        "KAKAO_CLIENT_ID",
        "KAKAO_APP_ID",
        "KAKAO_PRIMARY_ADMIN_KEY",
        "KAKAO_REDIRECT_URI",
        "KAKAO_WITHDRAWAL_DIGEST_SECRET"
    })
    void 필수_환경변수가_누락되면_초기화에_실패한다(String name) {

        // given
        var env = validEnvironment();

        env.remove(name);

        // when & then
        contextRunner(env).run(context -> {

            assertThat(context).hasFailed();

            assertThat(context.getStartupFailure())
                .hasStackTraceContaining(name);
        });
    }

    // ============================================================
    // 웹훅 설정 주입
    // ============================================================

    @Test
    void 카카오_웹훅_검증기에_환경변수가_정상적으로_주입된다() {

        contextRunner(validEnvironment()).run(context -> {

            assertThat(context).hasNotFailed();

            var validator = context.getBean(
                KakaoUnlinkRequestValidator.class);

            var result = validator.validate(
                "KakaoAK test-admin-key",
                "123456",
                "123",
                "UNLINK_FROM_APPS");

            assertThat(result)
                .isEqualTo(KakaoUnlinkRequestValidator.Result.VALID);
        });
    }

    @Test
    void 환경변수와_다른_어드민_키는_웹훅_검증에_실패한다() {

        contextRunner(validEnvironment()).run(context -> {

            assertThat(context).hasNotFailed();

            var validator = context.getBean(
                KakaoUnlinkRequestValidator.class);

            var result = validator.validate(
                "KakaoAK wrong-key",
                "123456",
                "123",
                "UNLINK_FROM_APPS");

            assertThat(result)
                .isEqualTo(
                    KakaoUnlinkRequestValidator.Result.INVALID_AUTHORIZATION);
        });
    }

    // ============================================================
    // 인증 정보 노출 방지
    // ============================================================

    @Test
    void 카카오_설정_객체를_출력해도_인증_정보가_노출되지_않는다() {

        contextRunner(validEnvironment()).run(context -> {

            assertThat(context).hasNotFailed();

            var properties = context.getBean(KakaoAuthProperties.class);

            assertThat(properties.toString())
                .doesNotContain("test-client-secret")
                .doesNotContain("test-admin-key")
                .doesNotContain(VALID_SECRET);
        });
    }
}
