package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.auth.FirstVoteCredit;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.vote.config.FirstVoteLinkProperties;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import com.swyp.vs.vote.repository.VoteReasonOptionRepository;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기기의 최초 투표가 익명이고 투표 뒤 정해진 시간 안에 로그인하면 그 투표를 계정에 연결하고 판결 포인트를 소급한다.
 * 로그인 트랜잭션이 커밋된 뒤 별도 트랜잭션에서 실행해, 실패해도 로그인은 유지된다. 회원 행을 먼저 잠가 같은 계정의 동시 로그인을
 * 직렬화하고, 잠금 뒤 읽으므로 앞선 로그인이 커밋한 연결을 본다. 연결 이벤트의 멱등 키로 계정당 한 번만 연결한다.
 * 두 계정이 같은 기기에서 동시에 로그인해도 member_id IS NULL 조건부 UPDATE로 한 계정만 연결된다.
 */
@Service
@RequiredArgsConstructor
class FirstVoteLinkService implements FirstVoteCredit {

    private final VoteRepository votes;
    private final VoteReasonOptionRepository voteReasons;
    private final OtherOpinionRepository otherOpinions;
    private final MemberQuery members;
    private final PollQuery polls;
    private final ServerEventLog serverEvents;
    private final VotePointAccrual pointAccrual;
    private final BadgeAwarder badges;
    private final FirstVoteLinkProperties properties;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void linkEligibleVote(long memberId, long deviceId, Instant loginCompletedAt) {
        if (!members.lockForSessionChange(memberId)) {
            return;
        }
        Vote vote = votes.findFirstByDeviceIdOrderByCreatedAtAscIdAsc(deviceId).orElse(null);
        if (vote == null
                || vote.getMemberId() != null
                || vote.getCreatedAt().plus(properties.window()).isBefore(loginCompletedAt)
                || serverEvents.hasLinkedVote(memberId)
                || votes.existsByPollIdAndMemberId(vote.getPollId(), memberId)) {
            return;
        }
        var poll = polls.findFinalizationTarget(vote.getPollId()).orElse(null);
        // 글쓴이는 자기 사연에 투표할 수 없으므로 다른 기기의 익명 투표도 연결하지 않는다.
        if (poll == null
                || Long.valueOf(memberId).equals(poll.authorId())
                || votes.linkMember(vote.getId(), memberId) != 1) {
            return;
        }
        otherOpinions.linkMember(vote.getId(), memberId);
        serverEvents.recordFirstVoteLinked(memberId, vote.getId(), vote.getPollId(), loginCompletedAt);
        pointAccrual.accrueLinked(
                vote,
                memberId,
                poll.category(),
                voteReasons.existsByIdVoteId(vote.getId()),
                otherOpinions.existsById(vote.getId()),
                loginCompletedAt);
        // 로그인 전에 마감됐으면 그 투표의 결과 행은 회원 없이 남아 있으므로 채우고 마감 뱃지를 다시 판정한다.
        if (poll.finalized()) {
            serverEvents.assignOutcomeMember(vote.getId(), memberId);
            badges.awardForFinalization(memberId, loginCompletedAt);
        }
    }
}
