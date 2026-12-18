package com.swyp.vs.report.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.ReviewTarget;
import com.swyp.vs.poll.PollModeration;
import com.swyp.vs.report.domain.Report;
import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportReceived;
import com.swyp.vs.report.domain.ReportReceived.HideCause;
import com.swyp.vs.report.domain.ReportTargetType;
import com.swyp.vs.report.dto.response.ReportResponse;
import com.swyp.vs.report.exception.ReportErrorCode;
import com.swyp.vs.report.repository.ReportRepository;
import com.swyp.vs.vote.OpinionModeration;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고를 접수하고 누적 규칙에 따라 대상을 숨긴다.
 *
 * <p>동시 신고는 대상(사연, 기타 의견) 행 잠금으로 순서대로 처리한다.
 * 잠금을 잡은 뒤에 반복 신고, 공개 상태, 진행 중 검토, 누적 건수를 확인하므로 숨김과 검토 생성은 한 번만 일어난다.
 * (대상, 기기), (대상, 회원) UNIQUE는 잠금이 빠졌을 때의 마지막 방어선이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    static final int HIDE_THRESHOLD = 3;

    private final ReportRepository reports;
    private final PollModeration polls;
    private final OpinionModeration opinions;
    private final ModerationQuery moderation;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * @param memberId 로그인 신고면 회원 id, 아니면 null
     * @param deviceId visitor_id 쿠키의 기기 id
     */
    @Transactional
    public ReportResult report(
            Long memberId, long deviceId, ReportTargetType targetType, String targetId, ReportReason reason) {
        Report.requireAllowed(targetType, reason);
        LockedTarget target = lock(targetType, targetId)
                .orElseThrow(() -> new BusinessException(ReportErrorCode.REPORT_TARGET_NOT_FOUND));
        long id = target.id();
        ReviewTarget reviewTarget = ReviewTarget.valueOf(targetType.name());

        // 재시도가 같은 결과를 받도록, 이미 접수한 신고는 대상이 숨겨지거나 삭제됐어도 처음 결과를 돌려준다.
        Optional<Report> existing = findExisting(targetType, id, memberId, deviceId);
        if (existing.isPresent()) {
            return new ReportResult(ReportResponse.from(existing.get(), targetId), false);
        }
        if (!target.isPublic()) {
            throw new BusinessException(ReportErrorCode.REPORT_TARGET_NOT_FOUND);
        }

        Report report = reports.save(Report.create(deviceId, memberId, targetType, id, reason, clock.instant()));
        moderation.openReviewIfAbsent(reviewTarget, id);

        // 마지막 운영자 결정 이후 접수된 신고만 센다. 사유 종류는 보지 않는다.
        Instant since = moderation.findLastDecidedAt(reviewTarget, id).orElse(null);
        HideCause hideCause = hideCause(report, targetType, id, since);
        Map<ReportReason, Long> reasonCounts = Map.of();
        if (hideCause != null && hide(targetType, id)) {
            reasonCounts = reasonCounts(targetType, id, since);
        } else {
            hideCause = null;
        }
        events.publishEvent(new ReportReceived(targetType, targetId, reason, hideCause, reasonCounts));
        return new ReportResult(ReportResponse.from(report, targetId), true);
    }

    /** 대상 행을 잠그고 내부 id와 공개 여부를 돌려준다. 사연은 slug, 기타 의견은 publicId로 찾는다. */
    private Optional<LockedTarget> lock(ReportTargetType targetType, String targetId) {
        return switch (targetType) {
            case POLL -> polls.lock(targetId).map(poll -> new LockedTarget(poll.id(), poll.isPublic()));
            case OPINION -> opinions.lock(targetId).map(opinion -> new LockedTarget(opinion.id(), opinion.isPublic()));
        };
    }

    private boolean hide(ReportTargetType targetType, long id) {
        return switch (targetType) {
            case POLL -> polls.hide(id);
            case OPINION -> opinions.hide(id);
        };
    }

    private HideCause hideCause(Report report, ReportTargetType targetType, long targetId, Instant since) {
        if (report.hidesImmediately()) {
            return HideCause.RIGHTS_VIOLATION_BY_MEMBER;
        }
        if (reports.countSince(targetType, targetId, since) >= HIDE_THRESHOLD) {
            return HideCause.THRESHOLD;
        }
        return null;
    }

    private Map<ReportReason, Long> reasonCounts(ReportTargetType targetType, long targetId, Instant since) {
        Map<ReportReason, Long> counts = new EnumMap<>(ReportReason.class);
        reports.countByReasonSince(targetType, targetId, since)
                .forEach(count -> counts.put(count.reason(), count.count()));
        return counts;
    }

    private Optional<Report> findExisting(ReportTargetType targetType, long targetId, Long memberId, long deviceId) {
        Optional<Report> byDevice = reports.findByTargetTypeAndTargetIdAndDeviceId(targetType, targetId, deviceId);
        if (byDevice.isPresent() || memberId == null) {
            return byDevice;
        }
        return reports.findByTargetTypeAndTargetIdAndMemberId(targetType, targetId, memberId);
    }

    private record LockedTarget(long id, boolean isPublic) {}

    /** @param created 새로 접수했으면 true, 반복 신고면 false */
    public record ReportResult(ReportResponse response, boolean created) {}
}
