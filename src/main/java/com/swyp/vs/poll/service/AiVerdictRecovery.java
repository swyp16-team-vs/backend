package com.swyp.vs.poll.service;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 서버 재시작 등으로 멈춘 PENDING 판결을 다시 생성한다. 선점은 조건부 UPDATE라 인스턴스가 여럿이어도 한 곳만 처리한다. */
@Component
@RequiredArgsConstructor
public class AiVerdictRecovery {

    private static final Logger log = LoggerFactory.getLogger(AiVerdictRecovery.class);

    static final Duration STALLED_AFTER = Duration.ofMinutes(1);
    private static final int BATCH_SIZE = 10;

    private final AiVerdictService verdicts;
    private final AiVerdictGenerator generator;

    @Scheduled(
            fixedDelayString = "${vs.ai.verdict-recovery-delay:PT30S}",
            initialDelayString = "${vs.ai.verdict-recovery-delay:PT30S}")
    public void recoverStalled() {
        int failedManual = verdicts.failStalledManual(STALLED_AFTER);
        if (failedManual > 0) {
            log.warn("failed stalled manual ai verdicts: count={}", failedManual);
        }
        for (StalledVerdict stalled : verdicts.findStalled(STALLED_AFTER, BATCH_SIZE)) {
            if (verdicts.claimStalled(stalled, STALLED_AFTER)) {
                log.warn(
                        "recovering stalled ai verdict: pollId={}, attempt={}",
                        stalled.pollId(),
                        stalled.attempt() + 1);
                generator.generate(stalled.pollId(), stalled.attempt() + 1);
            }
        }
    }
}
