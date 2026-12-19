package com.swyp.vs.vote.service;

import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.vote.config.PollFinalizationProperties;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 마감한 사연을 사연마다 별도 트랜잭션으로 판정한다. 실패한 사연은 마감 표시가 남지 않아 다음 실행에서 다시 처리된다. */
@Component
@RequiredArgsConstructor
public class PollFinalizationJob {

    private static final Logger log = LoggerFactory.getLogger(PollFinalizationJob.class);

    private final PollQuery polls;
    private final PollFinalizer finalizer;
    private final PollFinalizationProperties properties;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${vote.finalization.delay:PT1M}",
            initialDelayString = "${vote.finalization.delay:PT1M}")
    public int finalizeExpired() {
        int finalized = 0;
        var cutoff = clock.instant().minus(properties.grace());
        for (long pollId : polls.findFinalizationCandidates(cutoff, properties.batchSize())) {
            try {
                if (finalizer.finalizePoll(pollId)) {
                    finalized++;
                }
            } catch (PollFinalizer.AlreadyFinalizedException | DataIntegrityViolationException e) {
                log.debug("poll already finalized by another run: pollId={}", pollId);
            } catch (RuntimeException e) {
                log.warn("poll finalization failed: pollId={}", pollId, e);
            }
        }
        return finalized;
    }
}
