package com.swyp.vs.vote.service;

import com.swyp.vs.reward.BadgeAwarder;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 인기 사연가는 남의 투표로 글쓴이가 받는다. 투표 트랜잭션 안에서 주면 글쓴이 회원 행에도 FK 잠금이 걸려,
 * 두 회원이 서로의 사연을 동시에 기준 표로 만들 때 교착으로 투표가 실패할 수 있어 커밋 뒤 별도 트랜잭션에서 준다.
 * 비동기로 돌려, 커밋 직후 투표 스레드가 연결을 쥔 채 두 번째 연결을 기다리지 않게 한다(동시 투표 시 풀 고갈).
 * 실패해도 기준을 넘긴 뒤의 다음 투표에서 다시 시도된다.
 */
@Component
@RequiredArgsConstructor
class PopularAuthorBadgeListener {

    private static final Logger log = LoggerFactory.getLogger(PopularAuthorBadgeListener.class);

    private final BadgeAwarder badges;

    @Async
    @TransactionalEventListener
    public void on(PollVoteCounted event) {
        try {
            badges.awardPopularAuthor(event.authorId(), event.totalVotes());
        } catch (RuntimeException e) {
            log.warn("popular author badge failed", e);
        }
    }
}
