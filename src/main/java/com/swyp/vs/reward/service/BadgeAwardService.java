package com.swyp.vs.reward.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.domain.BadgeCode;
import com.swyp.vs.reward.domain.MemberBadge;
import com.swyp.vs.reward.repository.MemberBadgeRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 행동 즉시 판정 뱃지. 판정 근거는 사연이 삭제돼도 남는 서버 이벤트로 센다. */
@Service
@RequiredArgsConstructor
public class BadgeAwardService implements BadgeAwarder {

    private final BadgeGranter granter;
    private final ServerEventLog serverEvents;
    private final MemberBadgeRepository memberBadges;
    private final BadgeProperties thresholds;
    private final RewardProperties points;
    private final Clock clock;
    private final TransactionTemplate transaction;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UnlockedBadge> awardForVote(
            long memberId, String category, List<Instant> recentVoteTimes, Instant now) {
        var stats = serverEvents.voteStats(memberId, category, thresholds.dawnEndHour());
        Set<BadgeCode> satisfied = EnumSet.noneOf(BadgeCode.class);
        addIf(satisfied, stats.total() >= 1, BadgeCode.FIRST_VOTE);
        addIf(satisfied, stats.total() >= thresholds.votes(), BadgeCode.VOTES_100);
        addIf(satisfied, stats.total() >= thresholds.veteranVotes(), BadgeCode.VOTES_500);
        addIf(satisfied, stats.reasonSelected() >= thresholds.reasons(), BadgeCode.REASON_10);
        addIf(satisfied, stats.fullRead() >= thresholds.fullReads(), BadgeCode.FULL_READ_8);
        addIf(satisfied, stats.otherOpinion() >= thresholds.opinions(), BadgeCode.OPINION_10);
        if (stats.sameCategory() >= thresholds.categoryVotes()) {
            BadgeCode.ofCategory(category).ifPresent(satisfied::add);
        }
        addIf(satisfied, stats.categories() >= thresholds.categories(), BadgeCode.ALL_CATEGORIES);
        addIf(satisfied, stats.dawn() >= thresholds.dawnVotes(), BadgeCode.DAWN_VOTES_10);
        // 포인트는 하루 상한을 넘으면 연속 판결 +5를 주지 않지만, 뱃지는 상한과 무관하게 같은 연속 기준으로 판정한다.
        var vote = points.vote();
        addIf(
                satisfied,
                VoteStreak.reaches(recentVoteTimes, vote.streakCount(), vote.streakGap()),
                BadgeCode.VOTE_STREAK_5);
        return granter.grant(memberId, satisfied, now);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UnlockedBadge> awardForPollCreated(long memberId, Instant now) {
        long created = serverEvents.countPollCreated(memberId);
        Set<BadgeCode> satisfied = EnumSet.noneOf(BadgeCode.class);
        addIf(satisfied, created >= 1, BadgeCode.FIRST_POLL);
        addIf(satisfied, created >= thresholds.polls(), BadgeCode.POLLS_5);
        return granter.grant(memberId, satisfied, now);
    }

    @Override
    @Transactional
    public List<UnlockedBadge> awardFirstShare(long memberId) {
        return granter.grant(memberId, EnumSet.of(BadgeCode.FIRST_SHARE), clock.instant());
    }

    /** 기준 미만이면 트랜잭션을 열지 않고 끝내, 투표마다 불려도 연결을 잡지 않는다. */
    @Override
    public void awardPopularAuthor(long authorId, long totalVotes) {
        if (totalVotes < thresholds.popularPollVotes()) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            // 기준을 넘긴 사연은 투표마다 여기에 오므로, 이미 가졌으면 읽기 한 번으로 끝낸다.
            if (!memberBadges.existsById(new MemberBadge.Id(authorId, BadgeCode.POPULAR_POLL_30.id()))) {
                granter.grant(authorId, EnumSet.of(BadgeCode.POPULAR_POLL_30), clock.instant());
            }
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UnlockedBadge> awardForFinalization(long memberId, Instant now) {
        var stats = serverEvents.outcomeStats(memberId);
        Set<BadgeCode> satisfied = EnumSet.noneOf(BadgeCode.class);
        addIf(satisfied, stats.minority() >= thresholds.minorityVotes(), BadgeCode.MINORITY_5);
        addIf(satisfied, stats.majority() >= thresholds.majorityVotes(), BadgeCode.MAJORITY_10);
        addIf(satisfied, stats.tie() >= thresholds.tieVotes(), BadgeCode.BALANCE_3);
        addIf(satisfied, stats.aiAgree() >= thresholds.aiAgreeVotes(), BadgeCode.AI_AGREE_10);
        addIf(satisfied, stats.aiDisagree() >= thresholds.aiDisagreeVotes(), BadgeCode.AI_DISAGREE_10);
        return granter.grant(memberId, satisfied, now);
    }

    @Override
    public void awardShareMessenger(long sharerId) {
        if (serverEvents.countShareInflow(sharerId) < thresholds.shareInflowVotes()) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            if (!memberBadges.existsById(new MemberBadge.Id(sharerId, BadgeCode.SHARE_INFLOW_10.id()))) {
                granter.grant(sharerId, EnumSet.of(BadgeCode.SHARE_INFLOW_10), clock.instant());
            }
        });
    }

    private static void addIf(Set<BadgeCode> satisfied, boolean condition, BadgeCode code) {
        if (condition) {
            satisfied.add(code);
        }
    }
}
