CREATE TABLE poll (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    author_id        BIGINT,
    author_device_id BIGINT,
    slug             VARCHAR(96)  NOT NULL,
    title            VARCHAR(255) NOT NULL,
    category         VARCHAR(40)  NOT NULL,
    judge_type       VARCHAR(16)  NOT NULL,
    option_a         VARCHAR(255) NOT NULL,
    option_b         VARCHAR(255) NOT NULL,
    body             TEXT         NOT NULL,
    visibility       VARCHAR(16)  NOT NULL,
    revision         INT          NOT NULL DEFAULT 1,
    created_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at       DATETIME(6)  NOT NULL,
    finalized_at     DATETIME(6),
    deleted_at       DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_poll_slug UNIQUE (slug),
    INDEX idx_poll_feed (visibility, created_at, id),
    INDEX idx_poll_category_feed (visibility, category, created_at, id),
    INDEX idx_poll_finalize (finalized_at, expires_at),
    INDEX idx_poll_purge (deleted_at),
    INDEX idx_poll_author (author_id, created_at, id),
    CONSTRAINT fk_poll_author_device FOREIGN KEY (author_device_id) REFERENCES device (id) ON DELETE SET NULL,
    CONSTRAINT fk_poll_author FOREIGN KEY (author_id) REFERENCES member (id) ON DELETE SET NULL,
    CONSTRAINT ck_poll_category CHECK (category IN ('FRIEND', 'LOVE', 'FAMILY', 'SCHOOL', 'WORK', 'DAILY')),
    CONSTRAINT ck_poll_judge_type CHECK (judge_type IN ('BINARY', 'SCALE')),
    CONSTRAINT ck_poll_visibility CHECK (visibility IN ('PUBLIC', 'PENDING', 'HIDDEN', 'DELETED')),
    CONSTRAINT ck_poll_deleted CHECK ((visibility = 'DELETED') = (deleted_at IS NOT NULL)),
    CONSTRAINT ck_poll_revision CHECK (revision >= 1),
    CONSTRAINT ck_poll_expires CHECK (expires_at > created_at),
    CONSTRAINT ck_poll_finalized CHECK (finalized_at IS NULL OR finalized_at >= expires_at)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE reason_option (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    public_id     CHAR(22)    NOT NULL,
    poll_id       BIGINT      NOT NULL,
    side          VARCHAR(10) NOT NULL,
    body          TEXT        NOT NULL,
    is_edited     BOOLEAN     NOT NULL DEFAULT FALSE,
    display_order INT         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_reason_option_public_id UNIQUE (public_id),
    CONSTRAINT uk_reason_option_poll_id UNIQUE (poll_id, id),
    CONSTRAINT uk_reason_option_order UNIQUE (poll_id, side, display_order),
    CONSTRAINT fk_reason_option_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE,
    CONSTRAINT ck_reason_option_side CHECK (side IN ('A', 'B', 'COMMON')),
    CONSTRAINT ck_reason_option_order CHECK (display_order > 0)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE ai_verdict (
    poll_id            BIGINT      NOT NULL,
    poll_revision      INT         NOT NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count      TINYINT     NOT NULL DEFAULT 1,
    manual_retry_count TINYINT     NOT NULL DEFAULT 0,
    retry_excluded     BOOLEAN     NOT NULL DEFAULT FALSE,
    manual_attempt     BOOLEAN     NOT NULL DEFAULT FALSE,
    requested_at       DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    decision_value     INT,
    body               TEXT,
    model              VARCHAR(64),
    prompt_version     VARCHAR(32),
    generated_at       DATETIME(6),
    PRIMARY KEY (poll_id),
    CONSTRAINT fk_ai_verdict_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE,
    CONSTRAINT ck_ai_verdict_revision CHECK (poll_revision >= 1),
    CONSTRAINT ck_ai_verdict_decision CHECK (decision_value BETWEEN 0 AND 10),
    CONSTRAINT ck_ai_verdict_attempt CHECK (attempt_count BETWEEN 1 AND 5),
    CONSTRAINT ck_ai_verdict_manual CHECK (manual_retry_count BETWEEN 0 AND 3),
    CONSTRAINT ck_ai_verdict_manual_attempt CHECK (manual_retry_count <= attempt_count),
    CONSTRAINT ck_ai_verdict_retry_excluded CHECK (retry_excluded IN (0, 1)),
    CONSTRAINT ck_ai_verdict_status CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT ck_ai_verdict_result CHECK (
        (status = 'READY' AND decision_value IS NOT NULL AND body IS NOT NULL AND model IS NOT NULL
            AND prompt_version IS NOT NULL AND generated_at IS NOT NULL)
        OR (status IN ('PENDING', 'FAILED') AND decision_value IS NULL AND body IS NULL AND model IS NULL
            AND prompt_version IS NULL AND generated_at IS NULL))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE share_link (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    poll_id          BIGINT       NOT NULL,
    sharer_device_id BIGINT       NOT NULL,
    sharer_member_id BIGINT,
    token            VARCHAR(128) NOT NULL,
    created_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_share_link_token UNIQUE (token),
    CONSTRAINT uk_share_link_poll_id UNIQUE (poll_id, id),
    CONSTRAINT uk_share_link_member UNIQUE (poll_id, sharer_member_id),
    CONSTRAINT uk_share_link_device UNIQUE (poll_id, sharer_device_id),
    CONSTRAINT fk_share_link_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE,
    CONSTRAINT fk_share_link_device FOREIGN KEY (sharer_device_id) REFERENCES device (id) ON DELETE RESTRICT,
    CONSTRAINT fk_share_link_member FOREIGN KEY (sharer_member_id) REFERENCES member (id) ON DELETE SET NULL
) DEFAULT CHARSET = utf8mb4;
