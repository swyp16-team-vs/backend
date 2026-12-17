ALTER TABLE `member`
DROP FOREIGN KEY fk_member_image,
    DROP COLUMN image_id;

ALTER TABLE `level`
DROP FOREIGN KEY fk_level_image,
    DROP COLUMN image_id;

ALTER TABLE `badge`
DROP FOREIGN KEY fk_badge_image,
    DROP COLUMN image_id;

DROP TABLE image_asset;
