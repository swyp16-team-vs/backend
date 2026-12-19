package com.swyp.vs.activity.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.domain.ServerEvent;
import com.swyp.vs.activity.repository.ServerEventRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ServerEventService implements ServerEventLog {

    private final ServerEventRepository events;

    @Override
    public Optional<RecordedPollCreation> findPollCreation(String idempotencyKey) {
        return events.findByIdempotencyKey(idempotencyKey)
                .map(event -> new RecordedPollCreation(event.getPollId(), event.getRequestHash()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPollCreated(
            long memberId,
            Long deviceId,
            long pollId,
            String category,
            String idempotencyKey,
            byte[] requestHash,
            Instant now) {
        events.save(ServerEvent.pollCreated(memberId, deviceId, pollId, category, idempotencyKey, requestHash, now));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordAttendance(long memberId, long deviceId, LocalDate kstDate, Instant now) {
        return events.save(ServerEvent.attended(memberId, deviceId, kstDate, now))
                .getId();
    }
}
