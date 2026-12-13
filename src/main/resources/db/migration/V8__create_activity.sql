CREATE TABLE server_event (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    member_id       BIGINT,
    device_id       BIGINT,
    vote_id         BIGINT,
    poll_id         BIGINT,
    event_type      VARCHAR(40)  NOT NULL,
    idempotency_key VARCHAR(191) NOT NULL,
    request_hash    BINARY(32),
    occurred_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_server_event_idempotency UNIQUE (idempotency_key),
    CONSTRAINT uk_server_event_vote_type UNIQUE (vote_id, event_type),
    INDEX idx_server_event_type_time (event_type, occurred_at),
    CONSTRAINT fk_server_event_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE SET NULL,
    CONSTRAINT fk_server_event_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE SET NULL,
    CONSTRAINT fk_server_event_vote FOREIGN KEY (vote_id) REFERENCES vote (id) ON DELETE SET NULL,
    CONSTRAINT fk_server_event_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE SET NULL
) DEFAULT CHARSET = utf8mb4;
