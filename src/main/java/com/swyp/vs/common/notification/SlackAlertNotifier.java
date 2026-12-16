package com.swyp.vs.common.notification;

import java.net.http.HttpClient;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** Slack 웹훅으로 보낸다. 주소가 없거나 전송이 실패하면 경고만 남기고 넘어간다. */
@Component
public class SlackAlertNotifier implements AlertNotifier {

    private static final Logger log = LoggerFactory.getLogger(SlackAlertNotifier.class);

    private final AlertProperties properties;
    private final RestClient restClient;

    public SlackAlertNotifier(AlertProperties properties) {
        this.properties = properties;
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        requestFactory.setReadTimeout(properties.timeout());
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public void send(String message) {
        if (!StringUtils.hasText(properties.slackWebhookUrl())) {
            return;
        }
        try {
            restClient
                    .post()
                    .uri(properties.slackWebhookUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", message))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException exception) {
            // 주소가 담길 수 있는 예외 메시지는 남기지 않는다.
            log.warn("slack alert failed: {}", exception.getClass().getSimpleName());
        }
    }
}
