CREATE TABLE ai_call (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    member_id    BIGINT      NOT NULL,
    poll_id      BIGINT,
    type         VARCHAR(16) NOT NULL DEFAULT 'REASON',
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    input_hash   BINARY(32),
    result       JSON,
    requested_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_ai_call_daily (member_id, type, requested_at, status),
    CONSTRAINT fk_ai_call_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_call_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE SET NULL,
    CONSTRAINT ck_ai_call_status CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT ck_ai_call_type CHECK (type IN ('REASON', 'TEXT_CHECK')),
    CONSTRAINT ck_ai_call_result CHECK (result IS NULL OR status = 'READY')
) DEFAULT CHARSET = utf8mb4;
