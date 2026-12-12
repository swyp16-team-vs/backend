package com.swyp.vs.auth.service.oauth;

import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_KAKAO_FAILED;
import static com.swyp.vs.auth.exception.AuthErrorCode.AUTH_TEMPORARILY_UNAVAILABLE;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.swyp.vs.auth.config.KakaoAuthProperties;
import com.swyp.vs.common.exception.BusinessException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class KakaoRestClient implements KakaoClient {

    // 카카오 로그인을 시작하는 기본 주소
    private static final String AUTHORIZE_URL = "https://kauth.kakao.com/oauth/authorize";
    // 카카오 API를 호출할 수 있는 카카오 ACCESS TOKEN
    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    // ACCESS TOKEN 을 넣고 카카오에 사용자 회원번호 조회
    private static final String USER_INFO_URL = "https://kapi.kakao.com/v2/user/me";

    private final KakaoAuthProperties properties;
    private final RestClient restClient;

    /**
     * 카카오 OAuth 설정을 저장
     */
    public KakaoRestClient(KakaoAuthProperties properties) {
        this.properties = properties;

        // 연결 제한 시간 3초
        var httpClient =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        // 응답 읽기 제한 시간 5초
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        // 이 설정을 적용한 RestClient 를 생성해 카카오 API 호출에 사용
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public URI authorizationUri(String state) {
        requireKakaoConfiguration();

        // 인가 코드를 요청하는 URI 를 만든다.
        return UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
                .queryParam("response_type", "code")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("state", "{state}")
                .encode()
                .buildAndExpand(properties.clientId(), properties.redirectUri(), state)
                .toUri();
    }

    @Override
    public String exchangeCodeForSubject(String code) {
        // CODE 를 통해 카카오 회원번호를 조회
        requireKakaoConfiguration();

        String accessToken = requestAccessToken(code);
        return requestSubject(accessToken);
    }

    // 콜백에서 받은 code으로 카카오 access token 을 요청한다.
    private String requestAccessToken(String code) {

        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", properties.clientId());
        form.add("redirect_uri", properties.redirectUri());
        form.add("code", code);

        if (StringUtils.hasText(properties.clientSecret())) {
            form.add("client_secret", properties.clientSecret());
        }

        KakaoTokenResponse response;

        try {
            response = restClient
                    .post()
                    .uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(KakaoTokenResponse.class);
        } catch (RestClientResponseException exception) {
            if (isInvalidAuthorizationCode(exception)) {
                throw new BusinessException(AUTH_KAKAO_FAILED);
            }
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);

        } catch (RestClientException exception) {
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);
        }

        if (response == null || !StringUtils.hasText(response.accessToken())) {
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);
        }
        return response.accessToken();
    }

    // 카카오 access token 으로 사용자 정보를 조회
    private String requestSubject(String accessToken) {
        KakaoUserResponse response;
        try {
            response = restClient
                    .get()
                    .uri(USER_INFO_URL)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(KakaoUserResponse.class);
        } catch (RestClientException exception) {
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);
        }

        if (response == null || response.id() == null || response.id() <= 0) {
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);
        }
        return response.id().toString(); // id 반환
    }

    private static boolean isInvalidAuthorizationCode(RestClientResponseException exception) {
        if (exception.getStatusCode().value() != 400) {
            return false;
        }

        try {
            var error = exception.getResponseBodyAs(KakaoErrorResponse.class);
            return error != null && "KOE320".equals(error.errorCode());
        } catch (RestClientException | IllegalStateException ignored) {
            return false;
        }
    }

    private void requireKakaoConfiguration() {
        if (!StringUtils.hasText(properties.clientId()) || !StringUtils.hasText(properties.redirectUri())) {
            throw new BusinessException(AUTH_TEMPORARILY_UNAVAILABLE);
        }
    }

    private record KakaoTokenResponse(
            @JsonProperty("access_token") String accessToken) {}

    private record KakaoUserResponse(Long id) {}

    private record KakaoErrorResponse(
            @JsonProperty("error_code") String errorCode) {}
}
