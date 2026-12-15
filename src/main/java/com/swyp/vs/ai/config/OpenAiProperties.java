package com.swyp.vs.ai.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "openai")
public record OpenAiProperties(String apiKey, String model, String baseUrl, Duration connectTimeout, Duration timeout) {

    /** 키가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "OpenAiProperties[model=" + model + "]";
    }
}
