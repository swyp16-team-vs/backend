package com.swyp.vs.report.service;

import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportReceived;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 신고가 커밋된 뒤에만 알린다. 접수 알림을 보내고, 이 신고로 숨겼으면 숨김 알림을 따로 보낸다.
 * 대상 종류, 식별자, 사유만 담고 본문은 넣지 않는다. 전송이 실패해도 신고에는 영향이 없다.
 */
@Component
@RequiredArgsConstructor
class ReportAlertListener {

    private final AlertNotifier notifier;

    @Async
    @TransactionalEventListener
    void on(ReportReceived event) {
        notifier.send(receivedMessage(event));
        if (event.hideCause() != null) {
            notifier.send(hiddenMessage(event));
        }
    }

    static String receivedMessage(ReportReceived event) {
        // 비로그인 권리침해 신고는 바로 숨기지 않으므로, 운영자가 먼저 검토하도록 로그인 여부와 관계없이 표시한다.
        String prefix = event.reason() == ReportReason.RIGHTS_VIOLATION ? "[우선]" : "";
        return prefix + "[신고 접수] 대상=" + event.targetType() + ", id=" + event.publicTargetId() + ", 사유="
                + event.reason();
    }

    static String hiddenMessage(ReportReceived event) {
        String counts = event.reasonCounts().entrySet().stream()
                .map(entry -> entry.getKey() + " " + entry.getValue())
                .collect(Collectors.joining(", "));
        return "[신고 숨김] 대상=" + event.targetType() + ", id=" + event.publicTargetId() + ", 원인="
                + event.hideCause().description() + ", 사유별=" + counts;
    }
}
