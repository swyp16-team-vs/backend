package com.swyp.vs.report.service;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.report.domain.ReportReason;
import com.swyp.vs.report.domain.ReportReceived;
import com.swyp.vs.report.domain.ReportReceived.HideCause;
import com.swyp.vs.report.domain.ReportTargetType;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReportAlertListenerTest {

    @Mock
    private AlertNotifier notifier;

    @Test
    void 숨기지_않은_신고는_접수_알림만_보낸다() {
        listener().on(new ReportReceived(ReportTargetType.POLL, "abc", ReportReason.HATE_SPEECH, null, Map.of()));

        verify(notifier).send("[신고 접수] 대상=POLL, id=abc, 사유=HATE_SPEECH");
        verifyNoMoreInteractions(notifier);
    }

    @Test
    void 누적으로_숨기면_접수_알림_뒤에_사유별_건수를_담은_숨김_알림을_보낸다() {
        Map<ReportReason, Long> counts = new EnumMap<>(ReportReason.class);
        counts.put(ReportReason.HATE_SPEECH, 2L);
        counts.put(ReportReason.SPAM, 1L);

        listener()
                .on(new ReportReceived(
                        ReportTargetType.POLL, "abc", ReportReason.HATE_SPEECH, HideCause.THRESHOLD, counts));

        InOrder order = inOrder(notifier);
        order.verify(notifier).send("[신고 접수] 대상=POLL, id=abc, 사유=HATE_SPEECH");
        order.verify(notifier)
                .send(argThat(message -> message.startsWith("[신고 숨김] 대상=POLL, id=abc, 원인=신고 누적, 사유별=")
                        && message.contains("HATE_SPEECH 2")
                        && message.contains("SPAM 1")));
    }

    @Test
    void 로그인_권리침해로_숨기면_접수_알림을_우선으로_표시한다() {
        listener()
                .on(new ReportReceived(
                        ReportTargetType.POLL,
                        "abc",
                        ReportReason.RIGHTS_VIOLATION,
                        HideCause.RIGHTS_VIOLATION_BY_MEMBER,
                        Map.of(ReportReason.RIGHTS_VIOLATION, 1L)));

        verify(notifier).send("[우선][신고 접수] 대상=POLL, id=abc, 사유=RIGHTS_VIOLATION");
        verify(notifier).send("[신고 숨김] 대상=POLL, id=abc, 원인=로그인 권리침해 신고, 사유별=RIGHTS_VIOLATION 1");
    }

    @Test
    void 비로그인_권리침해_신고는_숨기지_않아도_접수_알림을_우선으로_표시한다() {
        listener().on(new ReportReceived(ReportTargetType.POLL, "abc", ReportReason.RIGHTS_VIOLATION, null, Map.of()));

        verify(notifier).send("[우선][신고 접수] 대상=POLL, id=abc, 사유=RIGHTS_VIOLATION");
        verifyNoMoreInteractions(notifier);
    }

    private ReportAlertListener listener() {
        return new ReportAlertListener(notifier);
    }
}
