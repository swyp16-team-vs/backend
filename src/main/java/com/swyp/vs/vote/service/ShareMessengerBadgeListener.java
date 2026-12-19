package com.swyp.vs.vote.service;

import com.swyp.vs.reward.BadgeAwarder;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 공유 메신저는 공유자가 받는다. 공유자 회원 행은 투표 트랜잭션의 잠금 집합(투표자, 글쓴이) 밖이라, 안에서 주면 FK 잠금으로
 * 교착이 날 수 있어 인기 사연가처럼 커밋 뒤 비동기 별도 트랜잭션에서 준다. 실패해도 다음 유입 투표에서 다시 시도된다.
 */
@Component
@RequiredArgsConstructor
class ShareMessengerBadgeListener {

    private static final Logger log = LoggerFactory.getLogger(ShareMessengerBadgeListener.class);

    private final BadgeAwarder badges;

    @Async
    @TransactionalEventListener
    public void on(ShareInflowCounted event) {
        try {
            badges.awardShareMessenger(event.sharerId());
        } catch (RuntimeException e) {
            log.warn("share messenger badge failed", e);
        }
    }
}
