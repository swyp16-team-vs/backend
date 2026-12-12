package com.swyp.vs.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "oauth_login_attempts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OauthLoginAttempt {

    @Id
    @Column(name = "state_hash", length = 64, nullable = false, updatable = false)
    private String stateHash;

    @Column(name = "visitor_cookie_digest", columnDefinition = "BINARY(32)", nullable = false)
    private byte[] visitorCookieDigest;

    @Column(name = "return_to", columnDefinition = "TEXT", nullable = false)
    private String returnTo;

    @Column(name = "from_first_vote", nullable = false)
    private boolean fromFirstVote;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "state_consumed_at")
    private Instant stateConsumedAt;

    @Column(name = "kakao_subject", length = 191)
    private String kakaoSubject;

    @Column(name = "signup_token_digest", columnDefinition = "BINARY(32)")
    private byte[] signupTokenDigest;

    @Column(name = "signup_expires_at")
    private Instant signupExpiresAt;

    @Column(name = "signup_consumed_at")
    private Instant signupConsumedAt;
}
