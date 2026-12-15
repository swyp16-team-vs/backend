package com.swyp.vs.ai.service;

import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.config.OpenAiProperties;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** OpenAI Responses API 호출. 재시도는 호출하는 쪽에서 정한다. */
@Component
public class OpenAiRestClient implements AiTextClient {

    private final OpenAiProperties properties;
    private final RestClient restClient;

    public OpenAiRestClient(OpenAiProperties properties) {
        this.properties = properties;

        var httpClient =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.timeout());

        this.restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public String generateJson(AiPrompt prompt) {
        if (!StringUtils.hasText(properties.apiKey()) || !StringUtils.hasText(properties.model())) {
            throw new AiCallException("not configured", false);
        }
        return outputText(send(prompt));
    }

    @Override
    public String model() {
        return properties.model();
    }

    private ResponseBody send(AiPrompt prompt) {
        Map<String, Object> format =
                Map.of("type", "json_schema", "name", prompt.schemaName(), "strict", true, "schema", prompt.schema());
        Map<String, Object> request = Map.of(
                "model", properties.model(),
                "instructions", prompt.instructions(),
                "input", PiiMasker.mask(prompt.input()),
                "store", false,
                "text", Map.of("format", format));
        try {
            return restClient
                    .post()
                    .uri("/v1/responses")
                    .headers(headers -> headers.setBearerAuth(properties.apiKey()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(ResponseBody.class);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            boolean retryable = status >= 500 || (status == 429 && !isQuotaExhausted(exception));
            throw new AiCallException("http " + status, retryable);
        } catch (RestClientException exception) {
            throw hasIoCause(exception)
                    ? new AiCallException("timeout or connection failure", true)
                    : new AiCallException("unreadable response", false);
        }
    }

    private static boolean isQuotaExhausted(RestClientResponseException exception) {
        return exception.getResponseBodyAsString().contains("insufficient_quota");
    }

    private static boolean hasIoCause(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private static String outputText(ResponseBody response) {
        if (response == null || !"completed".equals(response.status()) || response.output() == null) {
            throw new AiCallException("incomplete response", false);
        }
        return response.output().stream()
                .filter(item -> item.content() != null)
                .flatMap(item -> item.content().stream())
                .filter(content -> "output_text".equals(content.type()) && StringUtils.hasText(content.text()))
                .map(Content::text)
                .findFirst()
                .orElseThrow(() -> new AiCallException("no output text", false));
    }

    private record ResponseBody(String status, List<OutputItem> output) {}

    private record OutputItem(List<Content> content) {}

    private record Content(String type, String text) {}
}
