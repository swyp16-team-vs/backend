package com.swyp.vs.auth.repository;

import com.swyp.vs.auth.domain.WithdrawalGuard;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface WithdrawalGuardRepository extends Repository<WithdrawalGuard, Long> {

    /**
     * 해당 회원의 탈퇴 접수 기록이 있는지 확인한다.
     * 보호 API에서 이미 탈퇴가 접수된 계정의 접근을 차단한다.
     */
    boolean existsByMemberId(long memberId);

    /**
     * 동일한 카카오 계정의 보너스 제한 기록이 아직 유효한지 확인한다.
     * 재가입 처리에서 만료 전 기록이 하나라도 있으면 첫 보너스를 제한한다.
     */
    boolean existsBySubjectDigestAndExpiresAtAfter(byte[] subjectDigest, Instant now);

    /**
     * 회원 행의 잠금을 획득한 뒤 현재 탈퇴 기록을 조회한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select guard from WithdrawalGuard guard where guard.memberId = :memberId")
    Optional<WithdrawalGuard> findByMemberIdForUpdate(@Param("memberId") long memberId);

    /**
     * 내부 회원 ID에 연결된 탈퇴 접수 기록을 저장한다.
     */
    WithdrawalGuard save(WithdrawalGuard guard);
}
