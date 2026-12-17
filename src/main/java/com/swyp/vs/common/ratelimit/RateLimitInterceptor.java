package com.swyp.vs.common.ratelimit;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * {@link RateLimited} 메서드를 (규칙, 클라이언트 주소) 단위로 제한한다. 한 인스턴스 안에서만 센다.
 * 주소는 저장하거나 로그에 남기지 않고 메모리의 키로만 쓴다. 마지막 사용 시각은 벽시계가 아니라 단조 시계로 재므로 시각 주입이 필요 없다.
 */
@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final long IDLE_LIMIT_NANOS = RateLimitProperties.MAX_PERIOD.toNanos();

    private final RateLimitProperties properties;
    private final ConcurrentHashMap<String, Entry> buckets = new ConcurrentHashMap<>();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!properties.enabled() || !(handler instanceof HandlerMethod method)) {
            return true;
        }
        RateLimited limited = method.getMethodAnnotation(RateLimited.class);
        if (limited == null) {
            return true;
        }
        RateLimitProperties.Rule rule = properties.rule(limited.value());
        // 소비와 유휴 제거가 같은 키에서 겹치지 않도록 compute 안에서 소비한다.
        ConsumptionProbe[] consumed = new ConsumptionProbe[1];
        buckets.compute(limited.value() + ':' + request.getRemoteAddr(), (key, found) -> {
            Entry entry = found != null ? found : new Entry(rule);
            entry.lastUsedNanos = System.nanoTime();
            consumed[0] = entry.bucket.tryConsumeAndReturnRemaining(1);
            return entry;
        });
        ConsumptionProbe probe = consumed[0];
        if (probe.isConsumed()) {
            return true;
        }
        long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        response.setHeader("Retry-After", Long.toString(retryAfter));
        throw new BusinessException(CommonErrorCode.COMMON_RATE_LIMITED);
    }

    /** 오래 쓰지 않은 버킷을 지워 메모리가 계속 늘지 않게 한다. */
    @Scheduled(fixedDelayString = "PT10M")
    void evictIdle() {
        long now = System.nanoTime();
        for (String key : buckets.keySet()) {
            buckets.computeIfPresent(
                    key, (ignored, entry) -> now - entry.lastUsedNanos > IDLE_LIMIT_NANOS ? null : entry);
        }
    }

    private static final class Entry {

        private final Bucket bucket;
        private long lastUsedNanos;

        Entry(RateLimitProperties.Rule rule) {
            this.bucket = Bucket.builder()
                    .addLimit(Bandwidth.builder()
                            .capacity(rule.capacity())
                            .refillGreedy(rule.capacity(), rule.period())
                            .build())
                    .build();
        }
    }
}
