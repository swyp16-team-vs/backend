package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpServer;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.config.OpenAiProperties;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OpenAiRestClientTest {

    private static final AiPrompt PROMPT = new AiPrompt("지시", "전화 010-1234-5678", "sample", Map.of("type", "object"));

    private final AtomicReference<String> requestBody = new AtomicReference<>();

    private HttpServer server;
    private int status = 200;
    private String responseBody = """
            {"status":"completed","output":[{"type":"reasoning"},
             {"type":"message","content":[{"type":"output_text","text":"{\\"ok\\":true}"}]}]}
            """;
    private long delayMillis;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/responses", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void 개인정보를_가려_보내고_출력_텍스트를_돌려준다() {
        String result = client("key", Duration.ofSeconds(5)).generateJson(PROMPT);

        assertThat(result).isEqualTo("{\"ok\":true}");
        assertThat(requestBody.get())
                .contains("[개인정보]", "\"store\":false", "json_schema", "test-model")
                .doesNotContain("010-1234-5678");
    }

    @ParameterizedTest
    @CsvSource({
        "500, server_error, true",
        "429, rate_limit_exceeded, true",
        "429, insufficient_quota, false",
        "400, invalid_request_error, false"
    })
    void 오류_응답은_재시도_대상을_구분하고_본문을_담지_않는다(int errorStatus, String code, boolean retryable) {
        status = errorStatus;
        responseBody = "{\"error\":{\"code\":\"" + code + "\",\"message\":\"전화 010-1234-5678\"}}";

        AiCallException exception = failure("key");

        assertThat(exception.isRetryable()).isEqualTo(retryable);
        assertThat(exception).hasNoCause();
        assertThat(exception.getMessage()).isEqualTo("http " + errorStatus);
    }

    @Test
    void 시간_초과는_재시도_대상이다() {
        delayMillis = 2_000;

        assertThat(failure("key", Duration.ofMillis(300)).isRetryable()).isTrue();
    }

    @Test
    void 중간에_끊긴_응답은_실패다() {
        responseBody = "{\"status\":\"incomplete\",\"output\":[]}";

        assertThat(failure("key").isRetryable()).isFalse();
    }

    @Test
    void 키가_없으면_호출하지_않고_실패한다() {
        assertThat(failure("").isRetryable()).isFalse();
        assertThat(requestBody.get()).isNull();
    }

    private AiCallException failure(String apiKey) {
        // 정상 경로의 첫 호출이 느린 환경에서도 시간 초과로 오인하지 않도록 넉넉히 둔다.
        return failure(apiKey, Duration.ofSeconds(5));
    }

    private AiCallException failure(String apiKey, Duration timeout) {
        return catchThrowableOfType(
                AiCallException.class, () -> client(apiKey, timeout).generateJson(PROMPT));
    }

    private OpenAiRestClient client(String apiKey, Duration timeout) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new OpenAiRestClient(
                new OpenAiProperties(apiKey, "test-model", baseUrl, Duration.ofSeconds(3), timeout));
    }
}
