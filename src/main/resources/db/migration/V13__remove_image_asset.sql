ALTER TABLE member
DROP FOREIGN KEY fk_member_image,
    DROP COLUMN image_id,
    ADD COLUMN img_profile INT NOT NULL DEFAULT 1 AFTER level_id,
    ADD CONSTRAINT ck_member_img_profile
        CHECK (img_profile BETWEEN 1 AND 9);

ALTER TABLE level
DROP FOREIGN KEY fk_level_image,
    DROP COLUMN image_id;

ALTER TABLE badge
DROP FOREIGN KEY fk_badge_image,
    DROP COLUMN image_id;

DROP TABLE image_asset;
