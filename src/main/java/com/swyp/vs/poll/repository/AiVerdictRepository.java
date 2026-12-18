package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.AiVerdict;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    /** 오래된 순이다. 수동 시도는 사용자가 다시 누르는 흐름이라 제외한다. */
    @Query("""
            select v from AiVerdict v
            where v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.manualAttempt = false and v.requestedAt <= :threshold
            order by v.requestedAt
            """)
    List<AiVerdict> findStalled(Instant threshold, Limit limit);

    /** 여러 인스턴스가 같은 행을 잡아도 한 곳만 1건을 갱신한다. */
    @Modifying
    @Query("""
            update AiVerdict v set v.attemptCount = v.attemptCount + 1, v.requestedAt = :now
            where v.pollId = :pollId
              and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.manualAttempt = false
              and v.attemptCount = :attempt and v.attemptCount < 5
              and v.requestedAt <= :threshold
            """)
    int claimStalled(long pollId, int attempt, Instant threshold, Instant now);

    /** 5회를 다 쓰고도 멈춘 시도를 끝낸다. */
    @Modifying
    @Query("""
            update AiVerdict v set v.status = com.swyp.vs.poll.domain.AiVerdictStatus.FAILED
            where v.pollId = :pollId
              and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.manualAttempt = false
              and v.attemptCount = :attempt and v.attemptCount >= 5
              and v.requestedAt <= :threshold
            """)
    int failExhaustedStalled(long pollId, int attempt, Instant threshold);

    /** 멈춘 수동 시도는 다시 부르지 않고 FAILED로 끝낸다. 남은 횟수가 있으면 사용자가 다시 요청할 수 있다. */
    @Modifying
    @Query("""
            update AiVerdict v set v.status = com.swyp.vs.poll.domain.AiVerdictStatus.FAILED
            where v.status = com.swyp.vs.poll.domain.AiVerdictStatus.PENDING
              and v.manualAttempt = true and v.requestedAt <= :threshold
            """)
    int failStalledManual(Instant threshold);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from AiVerdict v where v.pollId = :pollId")
    Optional<AiVerdict> findByIdForUpdate(long pollId);

    /**현재 사연 버전에 대해 생성이 완료된 AI 판결을 조회한다.**/
    @Query("""
        select v
        from AiVerdict v
        join v.poll p
        where v.pollId = :pollId
          and v.status = com.swyp.vs.poll.domain.AiVerdictStatus.READY
          and v.pollRevision = p.revision
        """)
    Optional<AiVerdict> findReadyForCurrentRevision(long pollId);
}
