package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.ServerEventLog.VoteSubmission;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.PointRewarder;
import com.swyp.vs.reward.PointRewarder.VoteFacts;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/** 로그인 투표의 근거 이벤트, 포인트, 뱃지. 투표 트랜잭션 안에서 회원 행을 잠근 뒤에만 부른다. */
@Component
@RequiredArgsConstructor
class VotePointAccrual {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    // 연속 판결은 최근 5건과 그 앞 1건의 간격으로 판정한다.
    private static final int RECENT_VOTES = 6;

    private final VoteRepository votes;
    private final ServerEventLog serverEvents;
    private final PointRewarder rewards;
    private final BadgeAwarder badges;
    private final MemberQuery members;

    void accrue(Vote vote, String category, boolean reasonSelected, boolean otherOpinion) {
        long memberId = vote.getMemberId();
        Instant now = vote.getCreatedAt();
        long eventId = serverEvents.recordVoteSubmitted(
                new VoteSubmission(
                        memberId,
                        vote.getDeviceId(),
                        vote.getPollId(),
                        vote.getId(),
                        category,
                        vote.isFullRead(),
                        reasonSelected,
                        otherOpinion),
                now);
        Instant startOfToday = LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
        List<Instant> recentVoteTimes = votes.findRecentCreatedAt(memberId, Limit.of(RECENT_VOTES));
        rewards.rewardVote(
                new VoteFacts(
                        memberId,
                        vote.getPollId(),
                        eventId,
                        members.isFirstBonusEligible(memberId),
                        votes.countByMemberIdAndCreatedAtGreaterThanEqual(memberId, startOfToday),
                        recentVoteTimes,
                        vote.isFullRead(),
                        reasonSelected,
                        otherOpinion),
                now);
        badges.awardForVote(memberId, category, recentVoteTimes, now);
    }
}
