package com.swyp.vs.activity.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.domain.ServerEvent;
import com.swyp.vs.activity.repository.ServerEventRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ServerEventService implements ServerEventLog {

    private static final List<String> OUTCOME_TYPES =
            Arrays.stream(VoteOutcome.values()).map(VoteOutcome::eventType).toList();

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
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordVoteCast(VoteCast vote, Instant now) {
        events.save(ServerEvent.voteCast(vote, now));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPass(Long memberId, long deviceId, long pollId, String category, Instant now) {
        events.insertPassIfAbsent(memberId, deviceId, pollId, ServerEvent.passKey(deviceId, pollId), category, now);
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
    public void recordVoteOutcomes(long pollId, List<OutcomeRecord> outcomes, Instant now) {
        events.saveAll(outcomes.stream()
                .map(outcome -> ServerEvent.voteOutcome(outcome, pollId, now))
                .toList());
        events.flush();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assignOutcomeMember(long voteId, long memberId) {
        events.assignMember(voteId, memberId, OUTCOME_TYPES);
    }

    @Override
    public OutcomeStats outcomeStats(long memberId) {
        var row = events.outcomeStats(memberId);
        return new OutcomeStats(
                row.getMajority(), row.getMinority(), row.getTie(), row.getAiAgree(), row.getAiDisagree());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordShareInflow(Long sharerMemberId, long voterDeviceId, long voteId, long pollId, Instant now) {
        return events.save(ServerEvent.shareInflow(sharerMemberId, voterDeviceId, voteId, pollId, now))
                .getId();
    }

    @Override
    public long countShareInflow(long sharerMemberId) {
        return events.countByMemberIdAndEventType(sharerMemberId, ServerEvent.SHARE_INFLOW);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> recordPollVotesReached(long authorId, long pollId, Instant now) {
        if (events.existsByIdempotencyKey(ServerEvent.pollVotesReachedKey(pollId))) {
            return Optional.empty();
        }
        return Optional.of(
                events.save(ServerEvent.pollVotesReached(authorId, pollId, now)).getId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordFirstVoteLinked(long memberId, long voteId, long pollId, Instant now) {
        events.saveAndFlush(ServerEvent.firstVoteLinked(memberId, voteId, pollId, now));
    }

    @Override
    public boolean hasLinkedVote(long memberId) {
        return events.existsByIdempotencyKey(ServerEvent.firstVoteLinkKey(memberId));
    }

    @Override
    public Optional<Long> findLinkedVoteId(long memberId) {
        return events.findVoteIdByMemberIdAndEventType(memberId, ServerEvent.FIRST_VOTE_LINKED);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordPollDeleted(long memberId, long pollId, Instant now) {
        return events.save(ServerEvent.pollDeleted(memberId, pollId, now)).getId();
    }
}
