CREATE TABLE badge (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(80)  NOT NULL,
    category    VARCHAR(40)  NOT NULL,
    hint        VARCHAR(255) NOT NULL,
    code        VARCHAR(64)  NOT NULL,
    description TEXT         NOT NULL,
    image_id    BIGINT       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_badge_image FOREIGN KEY (image_id) REFERENCES image_asset (id) ON DELETE RESTRICT
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE member_badge (
    member_id  BIGINT      NOT NULL,
    badge_id   BIGINT      NOT NULL,
    earned_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    is_toasted BOOLEAN     NOT NULL DEFAULT FALSE,
    is_seen    BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (member_id, badge_id),
    CONSTRAINT fk_member_badge_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE,
    CONSTRAINT fk_member_badge_badge FOREIGN KEY (badge_id) REFERENCES badge (id) ON DELETE RESTRICT,
    CONSTRAINT ck_member_badge_seen CHECK (is_seen IN (0, 1))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE attendance (
    member_id  BIGINT      NOT NULL,
    kst_date   DATE        NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (member_id, kst_date),
    CONSTRAINT fk_attendance_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE point (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    member_id       BIGINT,
    poll_id         BIGINT,
    source_event_id BIGINT      NOT NULL,
    action_type     VARCHAR(40) NOT NULL,
    delta           INT         NOT NULL,
    created_at      DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_point_source UNIQUE (source_event_id, member_id, action_type),
    INDEX idx_point_member_time (member_id, created_at),
    CONSTRAINT fk_point_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE SET NULL,
    CONSTRAINT fk_point_poll FOREIGN KEY (poll_id) REFERENCES poll (id) ON DELETE SET NULL,
    CONSTRAINT fk_point_event FOREIGN KEY (source_event_id) REFERENCES server_event (id) ON DELETE RESTRICT
) DEFAULT CHARSET = utf8mb4;
