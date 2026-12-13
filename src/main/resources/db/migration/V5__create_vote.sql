CREATE TABLE vote (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    member_id      BIGINT,
    device_id      BIGINT      NOT NULL,
    poll_id        BIGINT      NOT NULL,
    share_link_id  BIGINT,
    read_full      BOOLEAN     NOT NULL DEFAULT FALSE,
    decision_value INT         NOT NULL,
    input_mode     VARCHAR(16) NOT NULL,
    created_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_vote_poll_id UNIQUE (poll_id, id),
    CONSTRAINT uk_vote_member UNIQUE (poll_id, member_id),
    CONSTRAINT uk_vote_device UNIQUE (poll_id, device_id),
    INDEX idx_vote_device_first (device_id, created_at, id),
    CONSTRAINT fk_vote_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE SET NULL,
    CONSTRAINT fk_vote_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE RESTRICT,
    CONSTRAINT fk_vote_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE,
    CONSTRAINT fk_vote_share_link FOREIGN KEY (share_link_id) REFERENCES share_link (id) ON DELETE SET NULL,
    CONSTRAINT ck_vote_decision CHECK (decision_value BETWEEN 0 AND 10),
    CONSTRAINT ck_vote_input_mode CHECK (input_mode IN ('SLIDER', 'BUTTON', 'SWIPE'))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE vote_reason_option (
    vote_id          BIGINT NOT NULL,
    reason_option_id BIGINT NOT NULL,
    poll_id          BIGINT NOT NULL,
    PRIMARY KEY (vote_id, reason_option_id),
    CONSTRAINT fk_vote_reason_option_vote FOREIGN KEY (poll_id, vote_id)
        REFERENCES vote (poll_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_vote_reason_option_reason FOREIGN KEY (poll_id, reason_option_id)
        REFERENCES reason_option (poll_id, id) ON DELETE CASCADE
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE other_opinion (
    vote_id    BIGINT      NOT NULL,
    public_id  CHAR(22)    NOT NULL,
    member_id  BIGINT,
    device_id  BIGINT,
    body       LONGTEXT    NOT NULL,
    visibility VARCHAR(16) NOT NULL DEFAULT 'PUBLIC',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (vote_id),
    CONSTRAINT uk_other_opinion_public_id UNIQUE (public_id),
    CONSTRAINT fk_other_opinion_vote FOREIGN KEY (vote_id) REFERENCES vote (id) ON DELETE CASCADE,
    CONSTRAINT fk_other_opinion_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE,
    CONSTRAINT fk_other_opinion_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE RESTRICT,
    CONSTRAINT ck_other_opinion_visibility CHECK (visibility IN ('PUBLIC', 'HIDDEN', 'DELETED'))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE poll_pass (
    device_id      BIGINT      NOT NULL,
    poll_id        BIGINT      NOT NULL,
    last_passed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (device_id, poll_id),
    CONSTRAINT fk_poll_pass_device FOREIGN KEY (device_id) REFERENCES device (id) ON DELETE CASCADE,
    CONSTRAINT fk_poll_pass_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE poll_vote_score_result (
    score      INT    NOT NULL,
    poll_id    BIGINT NOT NULL,
    vote_count BIGINT NOT NULL,
    PRIMARY KEY (score, poll_id),
    CONSTRAINT fk_poll_vote_score_result_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE CASCADE,
    CONSTRAINT ck_poll_vote_score_result_score CHECK (score BETWEEN 0 AND 10),
    CONSTRAINT ck_poll_vote_score_result_count CHECK (vote_count >= 0)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE poll_reason_result (
    poll_id          BIGINT NOT NULL,
    reason_option_id BIGINT NOT NULL,
    reason_count     BIGINT NOT NULL,
    PRIMARY KEY (poll_id, reason_option_id),
    CONSTRAINT fk_poll_reason_result_reason FOREIGN KEY (poll_id, reason_option_id)
        REFERENCES reason_option (poll_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_poll_reason_result_count CHECK (reason_count >= 0)
) DEFAULT CHARSET = utf8mb4;
