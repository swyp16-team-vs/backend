package com.swyp.vs.auth.domain;

import jakarta.persistence.*;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "withdrawal_guard")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WithdrawalGuard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", unique = true)
    private Long memberId;

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "completed_at")
    private Instant completedAt; // 회원 데이터 삭제, 정리 완료 시각

    @Column(name = "unlinked_at")
    private Instant unlinkedAt; // 카카오 연결해제가 완료된 시각

    @Column(name = "retry_count", nullable = false)
    private int retryCount; // 처리 실패 횟수

    @Column(name = "next_retry_at")
    private Instant nextRetryAt; // 다음 탈퇴 처리 작업을 실행할 수 있는 시각

    @Column(name = "subject_digest", columnDefinition = "BINARY(32)", nullable = false)
    private byte[] subjectDigest; // 카카오 회원번호 암호화된 값

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt; // 탈퇴 기록 보관 만료 시각

    // 탈퇴 접수 기록을 저장한다.
    public static WithdrawalGuard request(long memberId, byte[] subjectDigest, Instant now) {
        var guard = new WithdrawalGuard();
        guard.memberId = memberId;
        guard.subjectDigest = subjectDigest.clone();
        guard.requestedAt = now;
        guard.nextRetryAt = now;
        guard.expiresAt = now.plus(java.time.Duration.ofDays(30)); // 30일
        return guard;
    }

    // 카카오 연결이 해제되었음을 기록한다.
    // 웹훅이 중복되어도 최초 확인시각을 유지한다.
    public void confirmUnlink(Instant now) {

        if (unlinkedAt == null) {
            unlinkedAt = now;
            if (nextRetryAt == null) {
                nextRetryAt = now;
            }
        }
    }

    // 회원과 탍뢰 행을 잠근 상태에서 실행 기한을 예약한다.
    // 작업자가 중단되면 30초 후 다른 작업자가 이어받을 수 있다.
    public boolean claim(Instant now) {

        if (completedAt != null || (nextRetryAt != null && nextRetryAt.isAfter(now))) {

            return false;
        }

        nextRetryAt = now.plusSeconds(30).truncatedTo(ChronoUnit.MICROS);

        return true;
    }

    // 처리 실패 횟수에 따라 1분, 5분, 15분, 이후 1시간 간격으로 재시도한다.
    // 외부 연결 해제 여부는 변경하지 않아 정리 실패 시 중복 호출을 막는다.
    public void failed(Instant now) {

        retryCount++;

        int index = Math.min(retryCount, RETRY_DELAYS.size()) - 1;
        nextRetryAt = now.plus(RETRY_DELAYS.get(index));
    }

    // 회원 데이터 정리가 끝난 시각을 기록하고 회원 ID 연결을 끊는다.
    // 재가입 제한에 필요한 식별값과 만료 시각은 유지한다.
    public void complete(Instant now) {

        if (unlinkedAt == null) {
            throw new IllegalStateException("연결 해제 미확인");
        }

        completedAt = now; // 회원 데이터 정리 완료 시각
        expiresAt = now.plus(Duration.ofDays(30));
        nextRetryAt = null;
        memberId = null;
    }

    private static final List<Duration> RETRY_DELAYS =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofHours(1));
}
