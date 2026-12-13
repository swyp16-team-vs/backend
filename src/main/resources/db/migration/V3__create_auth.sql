CREATE TABLE oauth_login_attempts (
    state_hash            VARCHAR(64)  NOT NULL,
    visitor_cookie_digest BINARY(32)   NOT NULL,
    return_to             TEXT         NOT NULL,
    from_first_vote       BOOLEAN      NOT NULL DEFAULT FALSE,
    expires_at            DATETIME(6)  NOT NULL,
    state_consumed_at     DATETIME(6),
    kakao_subject         VARCHAR(191),
    signup_token_digest   BINARY(32),
    signup_expires_at     DATETIME(6),
    signup_consumed_at    DATETIME(6),
    PRIMARY KEY (state_hash),
    CONSTRAINT uk_oauth_signup_token UNIQUE (signup_token_digest)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE refresh_token (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    member_id    BIGINT      NOT NULL,
    device_id    BIGINT      NOT NULL,
    token_digest BINARY(32)  NOT NULL,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at   DATETIME(6) NOT NULL,
    rotated_at   DATETIME(6),
    revoked_at   DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_refresh_token_digest UNIQUE (token_digest),
    INDEX idx_refresh_token_member_device (member_id, device_id),
    CONSTRAINT fk_refresh_token_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_token_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE CASCADE
) DEFAULT CHARSET = utf8mb4;
