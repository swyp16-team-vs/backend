package com.swyp.vs.report.service;

import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.report.repository.ReportRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 보관 기간이 지난 신고와 제재 기록을 지운다. 여러 서버가 함께 실행해도 결과는 같다.
 * 신고 누적은 마지막 결정 이후만 세므로, 결정이 먼저 지워지면 그 전 신고를 다시 센다. 그래서 신고를 모두 지운 뒤 결정을 지운다.
 */
@Component
@RequiredArgsConstructor
public class ReportPurgeJob {

    private final ReportRepository reports;
    private final ModerationQuery moderation;
    private final ReportPurgeProperties properties;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${vs.report.purge.delay:PT1H}",
            initialDelayString = "${vs.report.purge.initial-delay:PT5M}")
    public void purgeExpired() {
        Instant cutoff = clock.instant()
                .atZone(ZoneOffset.UTC)
                .minus(properties.retention())
                .toInstant();
        int batchSize = properties.batchSize();
        while (purgeReports(cutoff, batchSize) == batchSize) {}
        while (moderation.purgeDecidedReviews(cutoff, batchSize) == batchSize) {}
    }

    /** 인덱스 없이 조건으로 지우면 훑은 행까지 잠그므로, 잠금 없이 id를 찾은 뒤 id로 지운다. */
    private int purgeReports(Instant cutoff, int batchSize) {
        List<Long> ids = reports.findIdsCreatedUntil(cutoff, Limit.of(batchSize));
        if (!ids.isEmpty()) {
            reports.deleteAllByIdInBatch(ids);
        }
        return ids.size();
    }
}
