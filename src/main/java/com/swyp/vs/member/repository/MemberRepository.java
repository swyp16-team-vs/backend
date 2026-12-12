package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.Member;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {
    // 카카오 콜백 -> 이미 가입한 사용자가 있는지 확인.
    Optional<Member> findByKakaoSubject(String kakaoSubject);
    // 닉네임 중복 여부
    boolean existsByNickname(String nickname);

    // lock을 걸 수 있는지 여부
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select member from Member member where member.id = :memberId")
    Optional<Member> findByIdForSessionUpdate(@Param("memberId") long memberId);
}
