package com.swyp.vs.auth.repository;

import com.swyp.vs.auth.domain.OauthLoginAttempt;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface OauthLoginAttemptRepository extends Repository<OauthLoginAttempt, String> {
    Optional<OauthLoginAttempt> findById(String stateHash);

    Optional<OauthLoginAttempt> findBySignupTokenDigest(byte[] signupTokenDigest);

    // 인증 시작할 때 데이터 저장
    @Modifying
    @Query(value = """
            INSERT INTO oauth_login_attempts (
                state_hash, visitor_cookie_digest, return_to, from_first_vote, expires_at
            ) VALUES (
                :stateHash, :visitorDigest, :returnTo, :fromFirstVote, :expiresAt
            )
            """, nativeQuery = true)
    int insertAttempt(
            @Param("stateHash") String stateHash,
            @Param("visitorDigest") byte[] visitorDigest,
            @Param("returnTo") String returnTo,
            @Param("fromFirstVote") boolean fromFirstVote,
            @Param("expiresAt") Instant expiresAt);

    // 카카오 콜백에서 Oauth state 를 사용 처리한다.
    // state와 방문자 쿠키 해시가 일치하고, 미사용이며, 만료 전인 행만 갱신한다.
    @Modifying
    @Query(value = """
            UPDATE OauthLoginAttempt a
                SET a.stateConsumedAt = :now
            WHERE a.stateHash = :stateHash
                AND a.visitorCookieDigest = :visitorDigest
                AND a.stateConsumedAt IS NULL
                AND a.expiresAt > :now
    """)
    int consumeState(
            @Param("stateHash") String stateHash,
            @Param("visitorDigest") byte[] visitorDigest,
            @Param("now") Instant now);

    // 가입 대기 토큰을 발급한다.
    // state 가 이미 소비도댔고, kakao_signup 대기 토큰이 아직 발급되지 않은 상태
    // kakao_signup 대기 토큰 원본은 쿠키로 전달, db에는 해시값만 저장한다.
    // return 1  = 가입 대기 정보 저장 성공, 0 = 조건 충족하는 행이 없음, 실패
    @Modifying
    @Query("""
        UPDATE OauthLoginAttempt a
        SET a.kakaoSubject = :kakaoSubject,
            a.signupTokenDigest = :signupDigest,
            a.signupExpiresAt = :signupExpiresAt
        WHERE a.stateHash = :stateHash
            AND a.stateConsumedAt IS NOT NULL
            AND a.signupTokenDigest IS NULL
    """)
    int issueSignupToken(
            @Param("stateHash") String stateHash,
            @Param("kakaoSubject") String kakaoSubject,
            @Param("signupDigest") byte[] signupDigest,
            @Param("signupExpiresAt") Instant signupExpiresAt);

    /**
     *  신규 가입 요청에서 kakao_signup 토큰을 사용처리한다.
     *  kakao_signup 토큰이 일치하고, 미사용이며, 가입 만료 전이면서,
     *  visit_id 쿠키 해시가 일치하는 행을 찾는다.
     *  return 1 = 소비 성공, 0 = 조건을 충족하는 행이 없다.
     */
    @Modifying
    @Query("""
        UPDATE OauthLoginAttempt a
            SET a.signupConsumedAt = :now
                WHERE a.signupTokenDigest = :signupDigest
                    AND a.visitorCookieDigest = :visitorDigest
                        AND a.signupConsumedAt IS NULL
                            AND a.signupExpiresAt > :now
    """)
    int consumeSignupToken(
            @Param("signupDigest") byte[] signupDigest,
            @Param("visitorDigest") byte[] visitorDigest,
            @Param("now") Instant now);

    /**
     * 연결 해제된 카카오 계정의 토큰을 모두 소비처리한다.
     * 예시 상황: 사용자가 카카오 인증을 마치고 가입화면에 머물다가 카카오에서 연결을 끊었을 때
     * -> 아직 사용하지 않고 만료되지도 않은 토큰을 처리한다.
     */
    @Modifying
    @Query("""
        update OauthLoginAttempt attempt
        set attempt.signupConsumedAt = :now
        where attempt.signupConsumedAt is null
         and attempt.kakaoSubject = :subject
         and attempt.signupExpiresAt > :now
""")
    int invalidatePendingSignupTokens(@Param("subject") String subject, @Param("now") Instant now);

    /**
     * 웹훅 수신 전에 인증을 마친 미사용 가입 토큰을 무효화한다.
     * 지연된 웹훅을 재처리할 때 이후의 로그인 시도는 보존한다.
     */
    @Modifying
    @Query("""
            update OauthLoginAttempt a set a.signupConsumedAt = :now
            where a.kakaoSubject = :subject and a.signupConsumedAt is null
              and a.stateConsumedAt <= :received and a.signupExpiresAt > :now
            """)
    int invalidateAtUnlink(
            @Param("subject") String subject, @Param("now") Instant now, @Param("received") Instant received);

    /**
     * 카카오 회원번호가 남아 있는 인증 시도 기록을 삭제한다.
     * 회원 데이터 정리와 같은 트랜잭션에서 실행한다.
     */
    @Modifying
    @Query("delete from OauthLoginAttempt a where a.kakaoSubject = :subject")
    int deleteForWithdrawal(@Param("subject") String subject);

    // state와 가입 대기 토큰이 모두 만료된 시도. 가입 화면에 머무는 사용자의 행은 남긴다.
    @Query("""
            select a.stateHash from OauthLoginAttempt a
            where a.expiresAt <= :cutoff
              and (a.signupExpiresAt is null or a.signupExpiresAt <= :cutoff)
            """)
    List<String> findExpiredStateHashes(@Param("cutoff") Instant cutoff, Limit limit);

    // 조회한 뒤 가입 대기 토큰이 발급된 행은 지우지 않도록 조건을 다시 확인한다.
    @Modifying
    @Query("""
            delete from OauthLoginAttempt a
            where a.stateHash in :stateHashes
              and (a.signupExpiresAt is null or a.signupExpiresAt <= :cutoff)
            """)
    int deleteExpired(@Param("stateHashes") Collection<String> stateHashes, @Param("cutoff") Instant cutoff);
}
