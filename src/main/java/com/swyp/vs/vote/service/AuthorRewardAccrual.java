package com.swyp.vs.vote.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.PointRewarder;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 남의 투표로 글쓴이가 받는 포인트(공유 유입, 기준 표 달성), 공유 유입 기록, 공유 메신저. 투표 커밋 뒤 별도 트랜잭션에서 준다.
 * 투표 트랜잭션이 글쓴이 행을 잠그면 사연 수정(사연 → 글쓴이 순)과 서로 막히므로 밖으로 뺐다.
 * 글쓴이와 공유자 행을 id 오름차순으로 잠가, 같은 글쓴이의 상한 집계와 같은 공유자의 누적 판정을 직렬화한다.
 */
@Component
@RequiredArgsConstructor
class AuthorRewardAccrual {

    private final MemberQuery members;
    private final ServerEventLog serverEvents;
    private final PointRewarder rewards;
    private final BadgeAwarder badges;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void accrue(AuthorRewardRequested event) {
        Long sharerId = event.shareInflow() ? event.sharerMemberId() : null;
        Long authorId = event.authorId();
        boolean authorLocked = false;
        boolean sharerLocked = false;
        // 그 사이 탈퇴한 회원은 잠기지 않으며 보상에서 뺀다.
        for (Long id : Stream.of(authorId, sharerId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList()) {
            boolean locked = members.lockForSessionChange(id);
            authorLocked |= locked && id.equals(authorId);
            sharerLocked |= locked && id.equals(sharerId);
        }

        if (event.shareInflow()) {
            long eventId = serverEvents.recordShareInflow(
                    sharerLocked ? sharerId : null,
                    event.voterDeviceId(),
                    event.voteId(),
                    event.pollId(),
                    event.votedAt());
            if (authorLocked) {
                rewards.rewardShareInflow(authorId, event.pollId(), eventId, event.votedAt());
            }
            if (sharerLocked) {
                badges.awardShareMessenger(sharerId);
            }
        }
        if (authorLocked) {
            rewards.rewardPollVotes(authorId, event.pollId(), event.totalVotes(), event.votedAt());
        }
    }
}
