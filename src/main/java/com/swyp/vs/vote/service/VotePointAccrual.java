package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.ServerEventLog.VoteSubmission;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.PointRewarder;
import com.swyp.vs.reward.PointRewarder.VoteFacts;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import com.swyp.vs.vote.repository.VoteRepository.RecentVote;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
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
        long eventId = recordSubmitted(vote, memberId, category, reasonSelected, otherOpinion);
        Instant startOfToday = LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
        List<Instant> recentVoteTimes = recentVoteTimes(memberId);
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

    /**
     * 30분 안에 로그인해 계정에 연결된 익명 첫 판결의 소급 적립. 로그인 시각이 아니라 투표 시각으로 순번과 새벽 판사를 센다.
     * 연결 전 판결은 로그인 후 판결이 아니므로 연속 판결(포인트, 뱃지)에는 넣지 않는다.
     */
    void accrueLinked(
            Vote vote, long memberId, String category, boolean reasonSelected, boolean otherOpinion, Instant now) {
        Instant votedAt = vote.getCreatedAt();
        long eventId = recordSubmitted(vote, memberId, category, reasonSelected, otherOpinion);
        Instant startOfVoteDay =
                LocalDate.ofInstant(votedAt, KST).atStartOfDay(KST).toInstant();
        List<Instant> onlyThisVote = List.of(votedAt);
        rewards.rewardVote(
                new VoteFacts(
                        memberId,
                        vote.getPollId(),
                        eventId,
                        members.isFirstBonusEligible(memberId),
                        votes.countByMemberIdAndCreatedAtBetween(memberId, startOfVoteDay, votedAt),
                        onlyThisVote,
                        vote.isFullRead(),
                        reasonSelected,
                        otherOpinion),
                now);
        badges.awardForVote(memberId, category, onlyThisVote, now);
    }

    private long recordSubmitted(
            Vote vote, long memberId, String category, boolean reasonSelected, boolean otherOpinion) {
        return serverEvents.recordVoteSubmitted(
                new VoteSubmission(
                        memberId,
                        vote.getDeviceId(),
                        vote.getPollId(),
                        vote.getId(),
                        category,
                        vote.isFullRead(),
                        reasonSelected,
                        otherOpinion),
                vote.getCreatedAt());
    }

    /** 연결된 익명 첫 판결은 연속 기록에서 뺀다. 계정당 한 건이라 한 건 더 읽고 걸러낸다. */
    private List<Instant> recentVoteTimes(long memberId) {
        Optional<Long> linkedVoteId = serverEvents.findLinkedVoteId(memberId);
        return votes.findRecentVotes(memberId, Limit.of(RECENT_VOTES + 1)).stream()
                .filter(recent ->
                        linkedVoteId.map(id -> !id.equals(recent.getId())).orElse(true))
                .limit(RECENT_VOTES)
                .map(RecentVote::getCreatedAt)
                .toList();
    }
}
