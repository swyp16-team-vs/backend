CREATE TABLE image_asset (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    object_key   VARCHAR(1024) NOT NULL,
    content_type VARCHAR(127)  NOT NULL,
    size_bytes   BIGINT        NOT NULL,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT ck_image_asset_size CHECK (size_bytes > 0)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE device (
    id                    BIGINT      NOT NULL AUTO_INCREMENT,
    visitor_cookie_digest BINARY(32)  NOT NULL,
    created_at            DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_device_visitor UNIQUE (visitor_cookie_digest)
) DEFAULT CHARSET = utf8mb4;
