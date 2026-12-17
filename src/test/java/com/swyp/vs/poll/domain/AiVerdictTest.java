package com.swyp.vs.poll.domain;

import static com.swyp.vs.poll.domain.PollFixtures.NOW;
import static com.swyp.vs.poll.domain.PollFixtures.poll;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AiVerdictTest {

    private static final Instant LATER = NOW.plusSeconds(60);

    @Test
    void 수정으로_다시_만들면_새_revision의_대기_상태가_되고_이전_판결은_지운다() {
        AiVerdict verdict = ready(AiVerdict.pending(poll(), NOW));

        assertThat(verdict.restartForEdit(2, LATER)).isTrue();

        assertThat(verdict.getStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(verdict.getPollRevision()).isEqualTo(2);
        assertThat(verdict.getAttemptCount()).isEqualTo(2);
        assertThat(verdict.getRequestedAt()).isEqualTo(LATER);
        assertThat(verdict.getDecisionValue()).isNull();
        assertThat(verdict.getBody()).isNull();
        assertThat(verdict.getModel()).isNull();
        assertThat(verdict.getPromptVersion()).isNull();
        assertThat(verdict.getGeneratedAt()).isNull();
        assertThat(verdict.isRetryExcluded()).isFalse();
    }

    @Test
    void 수동_재시도_중이었어도_수정_후_시도는_자동_시도다() {
        AiVerdict verdict = AiVerdict.pending(poll(), NOW);
        verdict.startManualRetry(NOW);

        verdict.restartForEdit(2, LATER);

        assertThat(verdict.isManualAttempt()).isFalse();
        assertThat(verdict.getManualRetryCount()).isEqualTo(1);
    }

    @Test
    void 전체_시도를_다_썼으면_판결_없이_재시도_제외로_둔다() {
        AiVerdict verdict = ready(AiVerdict.pending(poll(), NOW));
        ReflectionTestUtils.setField(verdict, "attemptCount", AiVerdict.ATTEMPT_LIMIT);

        assertThat(verdict.restartForEdit(2, LATER)).isFalse();

        assertThat(verdict.getStatus()).isEqualTo(AiVerdictStatus.FAILED);
        assertThat(verdict.isRetryExcluded()).isTrue();
        assertThat(verdict.getAttemptCount()).isEqualTo(AiVerdict.ATTEMPT_LIMIT);
        assertThat(verdict.getPollRevision()).isEqualTo(2);
        assertThat(verdict.getDecisionValue()).isNull();
        assertThat(verdict.getBody()).isNull();
        assertThat(verdict.remainingRetries()).isZero();
    }

    @Test
    void 네_번째_시도_뒤_수정하면_마지막_다섯_번째_시도를_시작한다() {
        AiVerdict verdict = AiVerdict.pending(poll(), NOW);
        ReflectionTestUtils.setField(verdict, "attemptCount", AiVerdict.ATTEMPT_LIMIT - 1);

        assertThat(verdict.restartForEdit(2, LATER)).isTrue();

        assertThat(verdict.getAttemptCount()).isEqualTo(AiVerdict.ATTEMPT_LIMIT);
        assertThat(verdict.getStatus()).isEqualTo(AiVerdictStatus.PENDING);
    }

    /** 결과 저장은 조건부 UPDATE라 도메인 메서드가 없어 필드를 직접 채운다. */
    private static AiVerdict ready(AiVerdict verdict) {
        ReflectionTestUtils.setField(verdict, "status", AiVerdictStatus.READY);
        ReflectionTestUtils.setField(verdict, "decisionValue", 7);
        ReflectionTestUtils.setField(verdict, "body", "요약");
        ReflectionTestUtils.setField(verdict, "model", "model");
        ReflectionTestUtils.setField(verdict, "promptVersion", "v1");
        ReflectionTestUtils.setField(verdict, "generatedAt", NOW);
        return verdict;
    }
}
