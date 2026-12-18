package com.swyp.vs.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReportTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @ParameterizedTest
    @CsvSource({
        "POLL,RIGHTS_VIOLATION",
        "POLL,PROHIBITED_TOPIC",
        "POLL,HATE_SPEECH",
        "POLL,PRIVACY_EXPOSURE",
        "POLL,MEANINGLESS_CONTENT",
        "OPINION,ABUSIVE_LANGUAGE",
        "OPINION,PRIVACY_EXPOSURE",
        "OPINION,SPAM",
        "OPINION,OFF_TOPIC"
    })
    void 대상_유형에_맞는_사유는_허용한다(ReportTargetType targetType, ReportReason reason) {
        assertThatCode(() -> Report.requireAllowed(targetType, reason)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"POLL,SPAM", "POLL,ABUSIVE_LANGUAGE", "OPINION,RIGHTS_VIOLATION", "OPINION,HATE_SPEECH"})
    void 대상_유형에_맞지_않는_사유는_reason_필드로_거절한다(ReportTargetType targetType, ReportReason reason) {
        assertThatThrownBy(() -> Report.create(1L, null, targetType, 1L, reason, NOW))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_VALIDATION_FAILED);
                    assertThat(e.getErrors()).extracting("field").containsExactly("reason");
                });
    }

    @Test
    void 로그인_권리침해_신고만_바로_숨긴다() {
        assertThat(poll(1L, ReportReason.RIGHTS_VIOLATION).hidesImmediately()).isTrue();
        assertThat(poll(null, ReportReason.RIGHTS_VIOLATION).hidesImmediately()).isFalse();
        assertThat(poll(1L, ReportReason.HATE_SPEECH).hidesImmediately()).isFalse();
    }

    private static Report poll(Long memberId, ReportReason reason) {
        return Report.create(1L, memberId, ReportTargetType.POLL, 1L, reason, NOW);
    }
}
