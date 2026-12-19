package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.poll.ShareLinkQuery.Attribution;
import com.swyp.vs.reward.PointRewarder;
import com.swyp.vs.vote.domain.Vote;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 남의 투표로 글쓴이가 받는 포인트(공유 유입, 기준 표 달성)와 공유 유입 기록. 투표자가 익명이어도 실행한다.
 * 투표 트랜잭션에서 투표자와 글쓴이 회원 행, 사연 행을 잠근 뒤에만 부른다. 사연 잠금 아래에서 세므로 상한과 1회 지급이 지켜진다.
 */
@Component
@RequiredArgsConstructor
class AuthorRewardAccrual {

    private final ServerEventLog serverEvents;
    private final PointRewarder rewards;
    private final ApplicationEventPublisher events;

    /**
     * @param authorId 글쓴이가 탈퇴했으면 null
     * @param attribution 공유 링크로 들어오지 않았으면 null
     */
    void accrue(Vote vote, Long authorId, Attribution attribution, long totalVotes) {
        long pollId = vote.getPollId();
        if (attribution != null && !attribution.isSharer(vote.getMemberId(), vote.getDeviceId())) {
            long eventId = serverEvents.recordShareInflow(
                    attribution.sharerMemberId(), vote.getDeviceId(), vote.getId(), pollId, vote.getCreatedAt());
            if (authorId != null) {
                rewards.rewardShareInflow(authorId, pollId, eventId, vote.getCreatedAt());
            }
            if (attribution.sharerMemberId() != null) {
                events.publishEvent(new ShareInflowCounted(attribution.sharerMemberId()));
            }
        }
        if (authorId != null) {
            rewards.rewardPollVotes(authorId, pollId, totalVotes, vote.getCreatedAt());
        }
    }
}
