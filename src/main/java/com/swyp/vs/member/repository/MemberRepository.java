package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.Member;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {
    // 카카오 콜백 -> 이미 가입한 사용자가 있는지 확인.
    Optional<Member> findByKakaoSubject(String kakaoSubject);

    // 닉네임 중복 여부
    boolean existsByNickname(String nickname);

    // 회원 ID 로 행을 조회하면서 쓰기 잠금을 획득한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select member from Member member where member.id = :memberId")
    Optional<Member> findByIdForSessionUpdate(@Param("memberId") long memberId);

    // 탈퇴 처리 중인 회원의 사연을 피드에서 숨긴다.
    @Modifying
    @Query(value = """
        UPDATE poll SET visibility = 'HIDDEN'
        WHERE author_id = :memberId
        AND visibility IN ('PUBLIC', 'PENDING')""", nativeQuery = true)
    int hideAuthoredPolls(@Param("memberId") long memberId);

    // 작성자의 사연 중 아직 삭제되지 않은 모든 사연을 삭제 상태로 바꾼다.
    // 기존 삭제 시각을 덮어쓰지 않고 공개 여부와 관계없이 처리한다.
    @Modifying
    @Query(value = """
        UPDATE poll
            SET visibility = 'DELETED', deleted_at = :now
                WHERE author_id = :memberId
                    AND deleted_at IS NULL
    """, nativeQuery = true)
    int deleteAuthoredPolls(@Param("memberId") long memberId, @Param("now") Instant now);

    // 30일 보관 기간이 지난 삭제 사연을 한 번에 최대 200건 삭제한다.
    // 한 트랜잭션에서 잠그는 사연 수를 제한하고 삭제 시각 순으로 처리한다.
    @Modifying
    @Query(value = """
                    DELETE FROM poll
                    WHERE visibility = 'DELETED'
                      AND deleted_at <= :cutoff
                    ORDER BY deleted_at, id
                    LIMIT 200
                    """, nativeQuery = true)
    int purgeDeletedPolls(@Param("cutoff") Instant cutoff);

    // 내가 쓴 사연 개수(공개 사연)
    @Query(value = """
                SELECT COUNT(*)
                FROM poll
                WHERE author_id = :memberId
                  AND visibility = 'PUBLIC'
                """, nativeQuery = true)
    int countPublicPollsByAuthorId(@Param("memberId") long memberId);

    @Query(value = """
                SELECT l.level_number FROM `member` m JOIN `level` l ON l.id = m.level_id
                WHERE m.id = :memberId
                """, nativeQuery = true)
    Optional<Integer> findLevelNumber(@Param("memberId") long memberId);

    // 현재 레벨보다 높을 때만 바꾼다. 조건을 UPDATE 안에서 검사해 동시 적립에도 레벨이 내려가지 않는다.
    @Modifying
    @Query(value = """
                UPDATE `member` m
                    JOIN `level` cur ON cur.id = m.level_id
                    JOIN `level` target ON target.id = :levelId
                SET m.level_id = target.id, m.updated_at = :now
                WHERE m.id = :memberId
                  AND cur.level_number < target.level_number
                """, nativeQuery = true)
    int promoteLevel(@Param("memberId") long memberId, @Param("levelId") long levelId, @Param("now") Instant now);
}
