-- 레벨 2~7을 등록한다. 1레벨은 V10에서 등록했다.
INSERT INTO `level` (level_number, name, short_name, min_points)
SELECT seed.level_number, seed.name, seed.short_name, seed.min_points
FROM (
    SELECT 2 AS level_number, '새내기 배심원' AS name, '새내기' AS short_name, 100 AS min_points
    UNION ALL SELECT 3, '성실 배심원', '성실', 300
    UNION ALL SELECT 4, '노련한 배심원', '노련한', 700
    UNION ALL SELECT 5, '명판관', '명판관', 1300
    UNION ALL SELECT 6, '대법관', '대법관', 2200
    UNION ALL SELECT 7, '몇대몇 솔로몬', '솔로몬', 3500
) seed
WHERE NOT EXISTS (SELECT 1 FROM `level` l WHERE l.level_number = seed.level_number);
