CREATE TABLE level (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    level_number INT         NOT NULL,
    name         VARCHAR(80) NOT NULL,
    short_name   VARCHAR(40) NOT NULL,
    min_points   INT         NOT NULL,
    image_id     BIGINT      NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_level_number UNIQUE (level_number),
    CONSTRAINT uk_level_min_points UNIQUE (min_points),
    CONSTRAINT fk_level_image FOREIGN KEY (image_id) REFERENCES image_asset (id) ON DELETE RESTRICT,
    CONSTRAINT ck_level_number CHECK (level_number BETWEEN 1 AND 7),
    CONSTRAINT ck_level_min_points CHECK (min_points >= 0)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE member (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    kakao_subject VARCHAR(191) NOT NULL,
    nickname      VARCHAR(81)  NOT NULL,
    device_id     BIGINT       NOT NULL,
    role          VARCHAR(16)  NOT NULL DEFAULT 'USER',
    level_id      BIGINT       NOT NULL,
    image_id      BIGINT       NOT NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_member_kakao_subject UNIQUE (kakao_subject),
    CONSTRAINT uk_member_nickname UNIQUE (nickname),
    CONSTRAINT uk_member_device UNIQUE (device_id),
    CONSTRAINT ck_member_role CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT fk_member_level FOREIGN KEY (level_id) REFERENCES level (id) ON DELETE RESTRICT,
    CONSTRAINT fk_member_image FOREIGN KEY (image_id) REFERENCES image_asset (id) ON DELETE RESTRICT,
    CONSTRAINT fk_member_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE RESTRICT
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE consent (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    member_id      BIGINT      NOT NULL,
    kind           VARCHAR(24) NOT NULL,
    policy_version VARCHAR(40) NOT NULL,
    accepted_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_consent_member_kind_version UNIQUE (member_id, kind, policy_version),
    CONSTRAINT fk_consent_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE,
    CONSTRAINT ck_consent_kind CHECK (kind IN ('MINIMUM_AGE', 'TERMS', 'PRIVACY'))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE nickname_word (
    id   BIGINT      NOT NULL AUTO_INCREMENT,
    type VARCHAR(16) NOT NULL,
    word VARCHAR(40) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_nickname_word UNIQUE (type, word),
    CONSTRAINT ck_nickname_word_type CHECK (type IN ('ADJECTIVE', 'ANIMAL'))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE withdrawal_guard (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    member_id      BIGINT,
    requested_at   DATETIME(6),
    completed_at   DATETIME(6),
    next_retry_at  DATETIME(6),
    subject_digest BINARY(32)  NOT NULL,
    expires_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_withdrawal_guard_member UNIQUE (member_id),
    INDEX idx_withdrawal_guard_expiry (expires_at),
    INDEX idx_withdrawal_guard_subject_expiry (subject_digest, expires_at),
    INDEX idx_withdrawal_guard_pending (completed_at, next_retry_at)
) DEFAULT CHARSET = utf8mb4;
