package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.ShareLink;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ShareLinkRepository extends JpaRepository<ShareLink, Long> {

    Optional<ShareLink> findByPollIdAndSharerMemberId(Long pollId, Long sharerMemberId);

    Optional<ShareLink> findByPollIdAndSharerDeviceId(Long pollId, Long sharerDeviceId);

    /**
     * 비로그인으로 만든 토큰에 회원을 연결한다. 이미 다른 회원이 연결됐으면 바꾸지 않는다.
     *
     * @return 연결했으면 1, 이미 회원이 있으면 0
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ShareLink s set s.sharerMemberId = :memberId where s.id = :id and s.sharerMemberId is null")
    int linkMember(Long id, Long memberId);
}
