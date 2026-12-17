package com.swyp.vs.moderation.service;

import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.moderation.domain.ReviewQueued;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** 검토 대상이 커밋된 뒤에만 알린다. 알림에는 slug와 사유만 담고, 전송이 실패해도 등록에는 영향이 없다. */
@Component
@RequiredArgsConstructor
class ReviewAlertListener {

    private final AlertNotifier notifier;

    @Async
    @TransactionalEventListener
    void on(ReviewQueued event) {
        notifier.send("[검토 대상 사연] slug=" + event.slug() + ", 사유=" + event.reasonDescription());
    }
}
