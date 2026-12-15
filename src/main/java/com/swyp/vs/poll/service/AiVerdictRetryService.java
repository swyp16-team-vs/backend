package com.swyp.vs.poll.service;

import static com.swyp.vs.poll.exception.PollErrorCode.*;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.AiVerdictRetryResponse;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 글쓴이가 FAILED 판결을 직접 다시 만든다. 생성은 커밋 뒤 비동기로 한 번만 시도한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiVerdictRetryService {

    private final PollRepository polls;
    private final AiVerdictRepository verdicts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional
    public AiVerdictRetryResponse retry(long memberId, String slug) {
        // 사연 행, 판결 행 순서로 잠근다. 잠금 읽기는 항상 최신 커밋 값을 읽는다.
        Poll poll = polls.findBySlugForUpdate(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        if (poll.getVisibility() == Visibility.DELETED || poll.getDeletedAt() != null) {
            throw new BusinessException(POLL_DELETED);
        }
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }
        AiVerdict verdict = verdicts.findByIdForUpdate(poll.getId())
                .orElseThrow(() -> new BusinessException(AI_VERDICT_NOT_RETRYABLE));

        // 이미 생성 중이면 횟수를 차감하지 않고 같은 응답을 준다.
        if (verdict.getStatus() == AiVerdictStatus.PENDING) {
            return AiVerdictRetryResponse.from(slug, verdict);
        }
        if (verdict.getStatus() != AiVerdictStatus.FAILED
                || poll.getVisibility() != Visibility.PUBLIC
                || verdict.isRetryExcluded()) {
            throw new BusinessException(AI_VERDICT_NOT_RETRYABLE);
        }
        var now = clock.instant();
        if (poll.isClosed(now)) {
            throw new BusinessException(POLL_ALREADY_CLOSED);
        }
        if (verdict.getManualRetryCount() >= AiVerdict.MANUAL_RETRY_LIMIT) {
            throw new BusinessException(AI_VERDICT_RETRY_LIMIT_EXCEEDED);
        }
        if (verdict.getAttemptCount() >= AiVerdict.ATTEMPT_LIMIT) {
            throw new BusinessException(AI_VERDICT_ATTEMPTS_EXHAUSTED);
        }

        verdict.startManualRetry(now);
        events.publishEvent(new AiVerdictRequested(poll.getId()));
        return AiVerdictRetryResponse.from(slug, verdict);
    }
}
