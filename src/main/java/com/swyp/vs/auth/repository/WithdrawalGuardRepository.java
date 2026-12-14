package com.swyp.vs.auth.repository;

import com.swyp.vs.auth.domain.WithdrawalGuard;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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
    @Query(
        "select guard from WithdrawalGuard guard " +
        "where guard.memberId = :memberId")
    Optional<WithdrawalGuard> findByMemberIdForUpdate(@Param("memberId") long memberId);

    /**
     * 내부 회원 ID에 연결된 탈퇴 접수 기록을 저장한다.
     */
    WithdrawalGuard save(WithdrawalGuard guard);

    /**
     * 재로그인 시 이전 회원의 카카오 연결 해제 여부를 확인한다.
     * 연결 해제가 확인된 계정만 즉시 정리할 수 있다.
     */
    boolean existsByMemberIdAndUnlinkedAtIsNotNull(long memberId);

    /**
     * 접수된 미완료 탈퇴 중 실행할 수 있는 회원을 조회한다.
     * 회원 ID 가 남아있꼬, 탈퇴가 접수되어있고, 탈퇴가 완료되지 않았고, 다시 처리할 시간이 된 회원
     */
    @Query("""
            select g.memberId from WithdrawalGuard g
            where g.memberId is not null and g.requestedAt is not null
              and g.completedAt is null
              and (g.nextRetryAt is null or g.nextRetryAt <= :now)
            order by g.nextRetryAt, g.id
            """)
    List<Long> pending(@Param("now") Instant now, Pageable page);

    /**
     * 보너스 제한 기한이 지난 식별값을 파기한다.
     * 회원 ID가 남아 있는 처리 중 작업은 보존한다.
     */
    @Modifying
    @Query("delete from WithdrawalGuard g where g.expiresAt <= :now and g.memberId is null")
    int purge(@Param("now") Instant now);
}
