CREATE TABLE report (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    device_id   BIGINT      NOT NULL,
    member_id   BIGINT,
    target_type VARCHAR(7)  NOT NULL,
    target_id   BIGINT      NOT NULL,
    reason      VARCHAR(48) NOT NULL,
    created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_report_device UNIQUE (target_type, target_id, device_id),
    CONSTRAINT uk_report_member UNIQUE (target_type, target_id, member_id),
    CONSTRAINT fk_report_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE RESTRICT,
    CONSTRAINT fk_report_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE SET NULL,
    CONSTRAINT ck_report_target_type CHECK (target_type IN ('POLL', 'OPINION')),
    CONSTRAINT ck_report_reason CHECK (
        (target_type = 'POLL' AND reason IN ('RIGHTS_VIOLATION', 'PROHIBITED_TOPIC', 'HATE_SPEECH',
            'PRIVACY_EXPOSURE', 'MEANINGLESS_CONTENT'))
        OR (target_type = 'OPINION' AND reason IN ('ABUSIVE_LANGUAGE', 'PRIVACY_EXPOSURE', 'SPAM', 'OFF_TOPIC')))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE review (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    target_type VARCHAR(7)  NOT NULL,
    target_id   BIGINT      NOT NULL,
    decision    VARCHAR(20),
    created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    decided_at  DATETIME(6),
    PRIMARY KEY (id),
    INDEX idx_review_queue (decided_at, created_at),
    CONSTRAINT ck_review_target_type CHECK (target_type IN ('POLL', 'OPINION')),
    CONSTRAINT ck_review_decision CHECK (decision IN ('RESTORE', 'HIDDEN', 'DELETE')),
    CONSTRAINT ck_review_decided CHECK ((decision IS NULL) = (decided_at IS NULL)),
    CONSTRAINT ck_review_decided_at CHECK (decided_at IS NULL OR decided_at >= created_at)
) DEFAULT CHARSET = utf8mb4;
