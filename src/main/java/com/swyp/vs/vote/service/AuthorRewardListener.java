package com.swyp.vs.vote.service;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** 커밋 뒤 비동기로 글쓴이 보상을 준다. 투표 스레드가 연결을 쥔 채 두 번째 연결을 기다리지 않게 한다. */
@Component
@RequiredArgsConstructor
class AuthorRewardListener {

    private static final Logger log = LoggerFactory.getLogger(AuthorRewardListener.class);

    private final AuthorRewardAccrual accrual;

    @Async
    @TransactionalEventListener
    public void on(AuthorRewardRequested event) {
        try {
            accrual.accrue(event);
        } catch (RuntimeException e) {
            log.warn("author reward failed", e);
        }
    }
}
