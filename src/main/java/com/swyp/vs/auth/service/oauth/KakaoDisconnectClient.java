package com.swyp.vs.auth.service.oauth;

import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import com.swyp.vs.auth.config.KakaoAuthProperties;

@Component
public class KakaoDisconnectClient { // 카카오 연결 해제 외부 API 를 담당

    private final String key;
    private final RestClient client;

    /**
     * 서버 시작 시 검증된 카카오 어드민 키를 사용한다.
     * 외부 API 연결과 응답 대기 시간을 제한한다.
     */
    public KakaoDisconnectClient(KakaoAuthProperties properties) {

        this.key = properties.primaryAdminKey();

        var factory = new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);

        client = RestClient.builder()
            .requestFactory(factory)
            .build();
    }

    record Result(Long id, Integer code) {}

    /**
     * 카카오 회원번호를 지정해 연결 해제를 요청하고 응답 ID 를 대조한다.
     * 이미 연결이 끊긴 경우에만 성공으로 간주하고 그 외 오류는 재시도할 수 있게 한다.
     */
    public void unlink(String subject) {

        var form = new LinkedMultiValueMap<String, String>();

        form.add("target_id_type", "user_id");
        form.add("target_id", subject);

        try {
            var result = client.post()
                    .uri("https://kapi.kakao.com/v1/user/unlink")
                    .header("Authorization", "KakaoAK " + key)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Result.class);

            if (result == null
                    || result.id() == null
                    || !subject.equals(result.id().toString())) {

                throw new IllegalStateException("카카오 연결 해제 확인 실패");
            }

        } catch (HttpClientErrorException.BadRequest ex) {

            var error = ex.getResponseBodyAs(Result.class);

            // 카카오 앱과 연결되지 않은 사용자는 연결 해제 완료로 처리한다.
            if (error == null || !Integer.valueOf(-101).equals(error.code())) {

                throw ex;
            }
        }
    }
}
