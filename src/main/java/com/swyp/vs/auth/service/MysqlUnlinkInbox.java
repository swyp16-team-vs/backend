package com.swyp.vs.auth.service;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * MySQL 기반 카카오 연결 해제 웹훅 접수 구현체.
 *
 * 탈퇴 접수 트랜잭션과 실제 회원 정리 작업을 분리한다.
 * 접수 이후의 처리 실패는 기존 탈퇴 스케줄러가 재시도한다.
 */
@Service
@ConditionalOnProperty(name = "auth.kakao.unlink-inbox-type", havingValue = "mysql", matchIfMissing = true)
public class MysqlUnlinkInbox implements UnlinkInbox {

    private static final Logger log = LoggerFactory.getLogger(MysqlUnlinkInbox.class);

    private static final long ACCEPT_TIMEOUT_SECONDS = 2L;

    private final WithdrawalService withdrawals;
    private final WithdrawalProcessor processor;
    private final Clock clock;

    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public MysqlUnlinkInbox(WithdrawalService withdrawals, WithdrawalProcessor processor, Clock clock) {

        this.withdrawals = withdrawals;
        this.processor = processor;
        this.clock = clock;
    }

    /**
     * 검증된 카카오 연결 해제 요청을 DB에 접수하고,
     * 커밋 후 대상 회원이 있으면 정리 작업을 비동기로 제출한다.
     * DB 접수 실패는 호출자에게 전파하고,
     * 정리 작업 제출이 거부되면 경고를 기록해 기존 스케줄러가 재처리하도록 한다.
     */
    @Override
    public void receive(String subject) {

        Instant received = clock.instant();
        // DB 접수하기
        var memberId = withdrawals.acceptKakaoUnlink(subject, received);

        // 회원 데이터 정리하기
        memberId.ifPresent(id -> {
            try {
                workers.execute(() -> finishSafely(id));
            } catch (RejectedExecutionException e) {
                // DB 접수 완료 후 회원 정리 작업 제출이 거부됐을 때
                log.warn("AUTH_KAKAO_UNLINK_CLEANUP_SUBMISSION_REJECTED");
            }
        });
    }

    /**
     * 카카오 연결 해제 요청을 DB에 접수한다.
     * 접수 트랜잭션이 커밋되면 응답 대기를 해제한다.
     */
    private void accept(String subject, Instant received, CompletableFuture<Void> accepted) {

        try {
            var memberId = withdrawals.acceptKakaoUnlink(subject, received);

            // DB 접수 트랜잭션 커밋 완료
            accepted.complete(null);

            // 기존 회원이 있는 경우에만 회원 정리를 수행한다.
            memberId.ifPresent(this::finishSafely);

        } catch (RuntimeException e) {

            log.error("AUTH_KAKAO_UNLINK_DATABASE_FAILED cause={}", e.getClass().getSimpleName());

            accepted.completeExceptionally(e);
        }
    }

    /**
     * 연결 해제가 확인된 회원의 데이터 정리를 진행한다.
     * 실패 시 withdrawal_guard 기록을 기반으로 재시도한다.
     */
    private void finishSafely(long memberId) {

        try {
            processor.finishConfirmed(memberId);

        } catch (RuntimeException e) {

            log.warn("AUTH_KAKAO_UNLINK_CLEANUP_FAILED cause={}", e.getClass().getSimpleName());
        }
    }

    /**
     * 애플리케이션 종료 시 신규 작업 접수를 중단하고
     * 진행 중인 작업이 완료될 때까지 기다린다.
     */
    @PreDestroy
    public void close() {
        workers.close();
    }
}
