package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.AiVerdict;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** 갱신은 모두 조건부다. 그 사이 다른 시도가 시작됐으면 0건이 되어 늦게 온 결과를 버린다. */
public interface AiVerdictRepository extends JpaRepository<AiVerdict, Long> {

    @Modifying
    @Query("""
            update AiVerdict v set v.attemptCount = v.attemptCount + 1, v.requestedAt = :now
            where v.pollId = :pollId
              and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.attemptCount = :attempt and v.attemptCount < 5
            """)
    int startNextAttempt(long pollId, int attempt, Instant now);

    @Modifying
    @Query("""
            update AiVerdict v
            set v.status = com.swyp.vs.poll.domain.AiVerdictStatus.READY, v.decisionValue = :decisionValue,
                v.body = :body, v.model = :model, v.promptVersion = :promptVersion, v.generatedAt = :now
            where v.pollId = :pollId
              and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.attemptCount = :attempt
            """)
    int complete(
            long pollId, int attempt, int decisionValue, String body, String model, String promptVersion, Instant now);

    @Modifying
    @Query("""
            update AiVerdict v set v.status = com.swyp.vs.poll.domain.AiVerdictStatus.FAILED
            where v.pollId = :pollId
              and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.attemptCount = :attempt
            """)
    int fail(long pollId, int attempt);
}
