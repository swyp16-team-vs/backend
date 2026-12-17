ALTER TABLE member
    ADD COLUMN img_profile INT NOT NULL DEFAULT 1 AFTER level_id,
    ADD CONSTRAINT ck_member_img_profile
        CHECK (img_profile BETWEEN 1 AND 9),
    MODIFY COLUMN image_id BIGINT NULL;

ALTER TABLE `level`
    MODIFY COLUMN image_id BIGINT NULL;

ALTER TABLE `badge`
    MODIFY COLUMN image_id BIGINT NULL;
