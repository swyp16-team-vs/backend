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
    public long recordPollCreated(
            long memberId,
            Long deviceId,
            long pollId,
            String category,
            String idempotencyKey,
            byte[] requestHash,
            Instant now) {
        return events.save(
                        ServerEvent.pollCreated(memberId, deviceId, pollId, category, idempotencyKey, requestHash, now))
                .getId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordAttendance(long memberId, long deviceId, LocalDate kstDate, Instant now) {
        return events.save(ServerEvent.attended(memberId, deviceId, kstDate, now))
                .getId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordVoteSubmitted(VoteSubmission vote, Instant now) {
        return events.save(ServerEvent.voteSubmitted(vote, now)).getId();
    }

    @Override
    public long countPollCreated(long memberId) {
        return events.countByMemberIdAndEventType(memberId, ServerEvent.POLL_CREATED);
    }

    @Override
    public VoteStats voteStats(long memberId, String category, int dawnEndHour) {
        var row = events.voteStats(memberId, ServerEvent.VOTE_SUBMITTED, category, dawnEndHour);
        return new VoteStats(
                row.getTotal(),
                row.getFullRead(),
                row.getReasonSelected(),
                row.getOtherOpinion(),
                row.getSameCategory(),
                row.getCategories(),
                row.getDawn());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordPollDeleted(long memberId, long pollId, Instant now) {
        return events.save(ServerEvent.pollDeleted(memberId, pollId, now)).getId();
    }
}
