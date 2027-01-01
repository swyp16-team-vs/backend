package com.swyp.vs.auth.repository;

import com.swyp.vs.auth.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends Repository<RefreshToken, Long> {
    // refresh 토큰 digest 로 refresh token 찾기
    Optional<RefreshToken> findByTokenDigest(byte[] tokenDigest);

    // refresh token 저장
    RefreshToken save(RefreshToken token);

    // refresh token 으로 member 찾기
    @Query("""
        select token.memberId from RefreshToken token
                where token.tokenDigest = :digest
        """)
    Optional<Long> findMemberIdByTokenDigest(@Param("digest") byte[] digest);

    // 비관적 락 & refresh 토큰의 rotation
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select token from RefreshToken token
        where token.tokenDigest = :digest
""")
    Optional<RefreshToken> findByTokenDigestForUpdate(@Param("digest") byte[] digest);

    // 멤버의 모든 기기 refresh token revoked_at 업데이트
    @Modifying
    @Query("""
        update RefreshToken token
        set token.revokedAt = :now
        where token.memberId = :memberId
        and token.revokedAt is null
        and token.expiresAt > :now
""")
    int revokeAllActiveByMemberId(@Param("memberId") long memberId, @Param("now") Instant now);

    /**
     * 해당 회원과 기기에 속한 refresh token 을 일괄 폐기한다.
     * 만료되었거나 이미 폐기된 토큰의 기록은 유지한다.
     */
    @Modifying
    @Query("""
        update RefreshToken token
            set token.revokedAt = :now
                where token.memberId = :memberId
                and token.deviceId = :deviceId
                and token.revokedAt is null
                and token.expiresAt > :now
    """)
    int revokeActiveByMemberAndDevice(
            @Param("memberId") long memberId, @Param("deviceId") long deviceId, @Param("now") Instant now);

    // 만료된 토큰의 id. 잠금 없이 읽어 사용 중인 토큰을 막지 않는다.
    @Query("select token.id from RefreshToken token where token.expiresAt <= :cutoff")
    List<Long> findExpiredIds(@Param("cutoff") Instant cutoff, Limit limit);

    @Modifying
    @Query("delete from RefreshToken token where token.id in :ids")
    int deleteByIds(@Param("ids") Collection<Long> ids);
}
