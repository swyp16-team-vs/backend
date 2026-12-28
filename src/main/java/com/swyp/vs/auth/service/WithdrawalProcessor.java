package com.swyp.vs.auth.service;

import com.swyp.vs.auth.domain.WithdrawalGuard;
import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.auth.service.oauth.KakaoDisconnectClient;
import com.swyp.vs.member.MemberQuery;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class WithdrawalProcessor { // 이미 접수된 탈퇴를 끝까지 처리하는 클래스

    private final MemberQuery members;
    private final WithdrawalGuardRepository withdrawals;
    private final OauthLoginAttemptRepository attempts;
    private final KakaoDisconnectClient kakao;
    private final Clock clock;
    private final TransactionTemplate transaction;

    /**
     * 짧은 트랜잭션에서 처리 기한을 예약한 뒤 잠금을 풀고 카카오를 호출한다.
     * 해제 확인을 먼저 커밋하므로 데이터 삭제 실패 시 정리만 재시도한다.
     */
    public void process(long id) {

        // 이미 열려있는 트랜잭션이 있는지 확인한다.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {

            throw new IllegalStateException("탈퇴 처리에 외부 트랜잭션이 있습니다.");
        }

        record Job(Instant lease, String subject) {}

        // 회원 행과 탈퇴 기록을 잠그고 처리 기한을 예약한다.
        Job job = transaction.execute(status -> {
            // 회원행을 먼저 잠그고 탈퇴 기록을 찾는다.
            var guard = lock(id);

            if (guard == null) {
                return null;
            }

            // guard.claim = 카카오 API 를 호출하는 동안에는 db lock 하지 않는다.
            // 대신 일정 시간동안 다른 작업이 회원의 탈퇴 처리를 시작하지 못하도록 한다.
            if (!guard.claim(clock.instant())) {
                throw new IllegalStateException("이미 처리 중입니다.");
            }

            String subject = guard.getUnlinkedAt() == null
                    ? members.findWithdrawalSubject(id).orElseThrow()
                    : null;

            return new Job(guard.getNextRetryAt(), subject);
        });

        if (job == null) {
            return;
        }

        try {
            String subject = job.subject();

            if (subject != null) {

                // DB 트랜잭션이 종료된 상태에서 카카오 API를 호출한다.
                kakao.unlink(subject);

                // 카카오 연결 해제 결과를 먼저 별도로 커밋한다.
                transaction.executeWithoutResult(status -> {
                    var guard = lock(id);

                    if (guard != null) {
                        guard.confirmUnlink(clock.instant());
                    }
                });
            }

            // 연결 해제 성공 후 실제 회원 데이터를 삭제한다.
            finish(id);

        } catch (RuntimeException e) {
            boolean completed = Boolean.TRUE.equals(transaction.execute(status -> {
                var guard = lock(id);

                if (guard == null) {
                    // 다른 처리자가 이미 회원 삭제를 커밋했다. -> 204 반환
                    return true;
                }

                // 회원이 남아있는 경우 -> 재시도를 예약
                if (job.lease().equals(guard.getNextRetryAt())) {
                    guard.failed(clock.instant());
                }
                return false;
            }));

            if (!completed) {
                throw e;
            }
        }
    }

    /**
     * 로그인 직전에 웹훅으로 해제된 이전 계정의 정리를 마친다.
     */
    public void finishConfirmed(long id) {

        if (withdrawals.existsByMemberIdAndUnlinkedAtIsNotNull(id)) {

            finish(id);
        }
    }

    /**
     * 회원 행을 먼저 잠그고 해당 회원의 탈퇴 접수 기록을 잠근다.
     * 다른 작업자가 이미 회원을 삭제했다면 중복 처리를 종료한다.
     */
    private WithdrawalGuard lock(long id) {

        if (!members.lockForSessionChange(id)) {
            return null;
        }

        return withdrawals.findByMemberIdForUpdate(id).orElseThrow();
    }

    /**
     * 카카오 연결 해제가 확인된 회원의 로그인 흔적과 계정 데이터를 정리한다.
     * 회원 삭제와 30일 보관 기한 확정을 함께 커밋한다.
     */
    private void finish(long id) {

        transaction.executeWithoutResult(status -> {
            // member, withdrawal_guard 테이블 lock
            var guard = lock(id);

            if (guard == null) {
                return;
            }

            if (guard.getUnlinkedAt() == null) {
                throw new IllegalStateException("연결 해제 미확인");
            }

            // OAuth 로그인 이력 삭제
            attempts.deleteForWithdrawal(members.findWithdrawalSubject(id).orElseThrow());

            Instant now = clock.instant();

            // member 데이터 정리: member 삭제 정책에 따라 연결된 테이블들 정리(CASCADE, SET NULL)
            members.deleteWithdrawnMember(id, now);

            // 탈퇴 처리 완료
            guard.complete(now);
        });
    }

    /**
     * 처리 기한이 지난 작업부터 최대 100건을 재시도한다.
     * 한 건이 실패해도 나머지 작업을 계속하고 로그에는 예외 종류만 남긴다.
     */
    @Scheduled(fixedDelay = 30000, initialDelay = 30000)
    public void retry() {
        // 회원 ID 가 남아있고, 탈퇴가 접수되어있고, 탈퇴가 완료되지 않았고, 다시 처리할 시간이 된 회원
        for (long id : withdrawals.pending(clock.instant(), PageRequest.of(0, 100))) { // 최대 100명

            try {
                process(id);

            } catch (RuntimeException e) {

                org.slf4j.LoggerFactory.getLogger(WithdrawalProcessor.class)
                        .warn("탈퇴 재처리 실패 cause={}", e.getClass().getSimpleName());
            }
        }
    }

    /**
     * 30일 보관 기한이 지난 탈퇴 식별값과 삭제 사연을 별도로 파기한다. soft delete
     * 사연에 연결된 투표와 의견은 외래 키를 통해 함께 삭제한다.
     */
    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void purge() {

        Instant now = clock.instant();

        transaction.executeWithoutResult(status -> withdrawals.purge(now));

        members.purgeDeletedPolls(now.minus(Duration.ofDays(30)));
    }
}
