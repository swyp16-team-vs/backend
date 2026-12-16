package com.swyp.vs.common.ratelimit;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 규칙 이름별 순간 요청 제한. 수치는 아직 확정 전이라 임시 기본값을 둔다. */
@ConfigurationProperties(prefix = "vs.rate-limit")
public record RateLimitProperties(boolean enabled, Map<String, Rule> rules) {

    private static final Rule FALLBACK = new Rule(30, Duration.ofMinutes(1));

    public RateLimitProperties {
        Map<String, Rule> merged = new HashMap<>();
        merged.put("poll-create", new Rule(10, Duration.ofMinutes(1)));
        merged.put("text-check", new Rule(30, Duration.ofMinutes(1)));
        if (rules != null) {
            merged.putAll(rules);
        }
        rules = Map.copyOf(merged);
    }

    public Rule rule(String name) {
        return rules.getOrDefault(name, FALLBACK);
    }

    /** @param capacity 기간 안에 허용하는 요청 수 */
    public record Rule(int capacity, Duration period) {}
}
