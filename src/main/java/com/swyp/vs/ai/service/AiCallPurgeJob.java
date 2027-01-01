package com.swyp.vs.ai.service;

import com.swyp.vs.ai.config.AiCallPurgeProperties;
import com.swyp.vs.ai.repository.AiCallRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 보관 기간이 지난 AI 호출 기록을 지운다. 여러 서버가 함께 실행해도 결과는 같다.
 * 조건으로 바로 지우면 인덱스가 없어 훑은 행까지 잠그므로, 잠금 없이 id를 찾은 뒤 id로 지운다.
 */
@Component
@RequiredArgsConstructor
public class AiCallPurgeJob {

    private final AiCallRepository calls;
    private final AiCallPurgeProperties properties;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${vs.ai.call-purge.delay:PT1H}",
            initialDelayString = "${vs.ai.call-purge.initial-delay:PT5M}")
    public void purgeExpired() {
        Instant cutoff = clock.instant()
                .atZone(ZoneOffset.UTC)
                .minus(properties.retention())
                .toInstant();
        List<Long> ids;
        do {
            ids = calls.findIdsRequestedUntil(cutoff, Limit.of(properties.batchSize()));
            if (!ids.isEmpty()) {
                calls.deleteAllByIdInBatch(ids);
            }
        } while (ids.size() == properties.batchSize());
    }
}
