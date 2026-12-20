package com.swyp.vs.reward.service;

import com.swyp.vs.reward.PointsAccruedEvent;
import com.swyp.vs.reward.domain.Point;
import com.swyp.vs.reward.domain.PointAction;
import com.swyp.vs.reward.repository.PointRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 포인트 적립의 단일 통로. 호출하는 쪽의 트랜잭션에 참여한다. */
@Component
@RequiredArgsConstructor
public class PointLedger {

    private final PointRepository points;
    private final ApplicationEventPublisher events;

    public record Entry(PointAction action, int delta) {}

    /**
     * 한 근거 이벤트에서 나온 적립을 저장하고 누적 포인트 이벤트를 한 번 발행한다. 이번에 적립한 합계를 반환한다.
     * 같은 (근거 이벤트, 사유)는 UNIQUE(uk_point_source)로 한 번만 저장된다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int grant(long memberId, Long pollId, long sourceEventId, List<Entry> entries, Instant now) {
        return grant(memberId, pollId, sourceEventId, entries, false, now);
    }

    /** {@code shown}이면 호출한 쪽이 응답으로 적립을 보여주므로 토스트 수령 대상에서 뺀다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int grant(long memberId, Long pollId, long sourceEventId, List<Entry> entries, boolean shown, Instant now) {
        if (entries.isEmpty()) {
            return 0;
        }
        int earned = 0;
        for (Entry entry : entries) {
            points.save(new Point(memberId, pollId, sourceEventId, entry.action(), entry.delta(), shown, now));
            earned += entry.delta();
        }
        events.publishEvent(new PointsAccruedEvent(memberId, points.sumDeltaByMemberId(memberId)));
        return earned;
    }
}
