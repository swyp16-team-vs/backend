package com.swyp.vs.poll.service;

import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 판결 생성의 DB 작업. 외부 호출과 분리해 트랜잭션을 짧게 둔다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiVerdictService {

    private final AiVerdictRepository verdicts;
    private final ReasonOptionRepository reasonOptions;
    private final Clock clock;

    Optional<VerdictJob> findPending(long pollId) {
        return verdicts.findById(pollId)
                .filter(verdict -> verdict.getStatus() == AiVerdictStatus.PENDING)
                .map(this::toJob);
    }

    @Transactional
    boolean startNextAttempt(VerdictJob job) {
        return verdicts.startNextAttempt(job.pollId(), job.attempt(), clock.instant()) == 1;
    }

    @Transactional
    void complete(VerdictJob job, int decisionValue, String body, String model, String promptVersion) {
        verdicts.complete(job.pollId(), job.attempt(), decisionValue, body, model, promptVersion, clock.instant());
    }

    @Transactional
    void fail(VerdictJob job) {
        verdicts.fail(job.pollId(), job.attempt());
    }

    /** 판결 기록과 연결된 사연, 이유 선택지를 읽어 생성 작업에 필요한 값으로 묶는다. */
    private VerdictJob toJob(AiVerdict verdict) {
        Poll poll = verdict.getPoll();
        var reasons = reasonOptions.findByPollIdOrderBySideAscDisplayOrderAsc(poll.getId()).stream()
                .map(option -> new VerdictJob.Reason(option.getSide().name(), option.getBody()))
                .toList();
        return new VerdictJob(
                poll.getId(),
                verdict.getAttemptCount(),
                verdict.isManualAttempt(),
                poll.getJudgeType(),
                poll.getTitle(),
                poll.getOptionA(),
                poll.getOptionB(),
                poll.getBody(),
                reasons);
    }
}
