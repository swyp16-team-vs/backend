package com.swyp.vs.reward.service;

import com.swyp.vs.reward.PointRewarder;
import com.swyp.vs.reward.domain.PointAction;
import com.swyp.vs.reward.repository.PointRepository;
import com.swyp.vs.reward.service.PointLedger.Entry;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 원본(사연, 투표, 삭제)과 같은 트랜잭션에서 적립한다. 하루 순번은 회원 잠금 아래에서 셀 때만 정확하고, 나중에 재처리하면 다른 시점에 다시 세게 되기 때문이다.
 * 중복은 예외를 잡아 거르지 않고 exists/count로 판정한다. 잡은 예외도 트랜잭션을 롤백 전용으로 만든다.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PointRewardService implements PointRewarder {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final PointLedger ledger;
    private final PointRepository points;
    private final RewardProperties properties;

    @Override
    public int rewardPollCreated(
            long memberId, long pollId, long sourceEventId, boolean firstBonusEligible, Instant now) {
        var settings = properties.poll();
        List<Entry> entries = new ArrayList<>();
        if (firstBonusEligible && !points.existsByMemberIdAndActionType(memberId, PointAction.FIRST_POLL.name())) {
            entries.add(new Entry(PointAction.FIRST_POLL, settings.first()));
        }
        // 지급한 건수로 세므로 삭제로 회수해도 그날 한도는 돌아오지 않는다.
        long grantedToday = points.countByMemberIdAndActionTypeAndCreatedAtGreaterThanEqual(
                memberId, PointAction.POLL_REGISTRATION.name(), startOfDay(now));
        if (grantedToday < settings.dailyRegistrationLimit()) {
            entries.add(new Entry(PointAction.POLL_REGISTRATION, settings.registration()));
        }
        return ledger.grant(memberId, pollId, sourceEventId, entries, now);
    }

    @Override
    public void revokePollRegistration(long memberId, long pollId, long sourceEventId, Instant now) {
        // 지급 뒤 설정값이 바뀌어도 받은 만큼만 되돌리도록 원장의 실제 지급액을 쓴다.
        points.findDeltaByPollIdAndActionType(pollId, PointAction.POLL_REGISTRATION.name())
                .ifPresent(granted -> ledger.grant(
                        memberId,
                        pollId,
                        sourceEventId,
                        List.of(new Entry(PointAction.POLL_REGISTRATION_REVOKED, -granted)),
                        now));
    }

    @Override
    public int rewardVote(VoteFacts facts, Instant now) {
        var settings = properties.vote();
        if (facts.dailyOrdinal() > settings.dailyCap()) {
            return 0;
        }
        List<Entry> entries = new ArrayList<>();
        if (facts.firstBonusEligible()
                && !points.existsByMemberIdAndActionType(facts.memberId(), PointAction.FIRST_VOTE.name())) {
            entries.add(new Entry(PointAction.FIRST_VOTE, settings.first()));
        }
        int base = facts.dailyOrdinal() <= settings.highUntil() ? settings.highBase() : settings.lowBase();
        entries.add(new Entry(PointAction.VOTE, base));
        if (facts.fullRead()) {
            entries.add(new Entry(PointAction.VOTE_FULL_READ, settings.fullRead()));
        }
        if (facts.reasonSelected()) {
            entries.add(new Entry(PointAction.VOTE_REASON, settings.reason()));
        }
        if (facts.otherOpinion()) {
            entries.add(new Entry(PointAction.VOTE_OTHER_OPINION, settings.otherOpinion()));
        }
        if (reachesStreak(facts.recentVoteTimes(), settings.streakCount(), settings.streakGap())) {
            entries.add(new Entry(PointAction.VOTE_STREAK_5, settings.streak()));
        }
        return ledger.grant(facts.memberId(), facts.pollId(), facts.sourceEventId(), entries, now);
    }

    /**
     * 최근 {@code count}건의 간격이 모두 {@code gap} 이내이고, 그 앞 판결이 없거나 {@code gap}보다 멀면 이번이 연속 기록의 정확히 count번째다.
     * 정확히 그 순간에만 참이라 같은 방문에서는 한 번만 주고, 기록이 끊긴 뒤 다시 채우면 또 준다.
     */
    static boolean reachesStreak(List<Instant> newestFirst, int count, Duration gap) {
        if (newestFirst.size() < count) {
            return false;
        }
        for (int i = 1; i < count; i++) {
            if (exceeds(newestFirst.get(i), newestFirst.get(i - 1), gap)) {
                return false;
            }
        }
        return newestFirst.size() == count || exceeds(newestFirst.get(count), newestFirst.get(count - 1), gap);
    }

    private static boolean exceeds(Instant earlier, Instant later, Duration gap) {
        return Duration.between(earlier, later).compareTo(gap) > 0;
    }

    private static Instant startOfDay(Instant now) {
        return LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
    }
}
