package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.ServerEventLog.OutcomeRecord;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.vote.config.PollFinalizationProperties;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 사연 하나의 마감 판정. 투표별 결과를 서버 이벤트로 남기고 마감 뱃지를 준다. */
@Component
@RequiredArgsConstructor
public class PollFinalizer {

    private final PollQuery polls;
    private final VoteRepository votes;
    private final ServerEventLog serverEvents;
    private final BadgeAwarder badges;
    private final PollFinalizationProperties properties;
    private final Clock clock;

    /**
     * 이미 마감 처리됐으면 아무것도 바꾸지 않고 false를 반환한다.
     * 사연 행은 마지막 조건부 UPDATE에서만 잠근다. 늦게 온 투표가 회원 → 사연 순으로 잠그므로, 결과 이벤트의 회원 FK 잠금보다
     * 사연 잠금을 먼저 잡으면 교착이 난다. 동시에 돈 배치는 결과 이벤트 UNIQUE나 이 UPDATE에서 져서 전부 롤백된다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean finalizePoll(long pollId) {
        Instant now = clock.instant();
        var target = polls.findFinalizationTarget(pollId).orElse(null);
        if (target == null || target.finalized()) {
            return false;
        }
        if (target.isPublic()) {
            List<Vote> pollVotes = votes.findByPollIdOrderByIdAsc(pollId);
            if (pollVotes.size() >= properties.minVotes()) {
                List<OutcomeRecord> outcomes = VoteOutcomeJudge.judge(pollVotes, target.aiDecisionValue());
                serverEvents.recordVoteOutcomes(pollId, outcomes, now);
                outcomes.stream()
                        .map(OutcomeRecord::memberId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted()
                        .forEach(memberId -> badges.awardForFinalization(memberId, now));
            }
        }
        if (polls.markFinalized(pollId, now) != 1) {
            throw new AlreadyFinalizedException();
        }
        return true;
    }

    /** 다른 배치가 먼저 마감했다. 이번 트랜잭션의 결과 기록을 롤백한다. */
    static class AlreadyFinalizedException extends RuntimeException {}
}
