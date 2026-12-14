-- 가입에 필요한 기본 이미지와 1레벨을 등록한다.
INSERT INTO image_asset (object_key, content_type, size_bytes)
SELECT 'profiles/default.png', 'image/png', 1738690
WHERE NOT EXISTS (SELECT 1 FROM image_asset WHERE object_key = 'profiles/default.png');

INSERT INTO image_asset (object_key, content_type, size_bytes)
SELECT 'levels/level-1.png', 'image/png', 10200
WHERE NOT EXISTS (SELECT 1 FROM image_asset WHERE object_key = 'levels/level-1.png');

INSERT INTO `level` (level_number, name, short_name, min_points, image_id)
SELECT 1, '견습 배심원', '견습', 0, a.id
FROM image_asset a
WHERE a.object_key = 'levels/level-1.png'
  AND NOT EXISTS (SELECT 1 FROM `level` WHERE level_number = 1)
ORDER BY a.id
LIMIT 1;

-- 기존 단어는 유지하고 빠진 조합 요소만 추가한다.
INSERT INTO nickname_word (`type`, word)
SELECT seed.kind, seed.word
FROM (
    SELECT 'ADJECTIVE' AS kind, '공정한' AS word
    UNION ALL SELECT 'ADJECTIVE', '침착한'
    UNION ALL SELECT 'ADJECTIVE', '꼼꼼한'
    UNION ALL SELECT 'ADJECTIVE', '다정한'
    UNION ALL SELECT 'ADJECTIVE', '용감한'
    UNION ALL SELECT 'ANIMAL', '햄스터'
    UNION ALL SELECT 'ANIMAL', '토끼'
    UNION ALL SELECT 'ANIMAL', '수달'
    UNION ALL SELECT 'ANIMAL', '고양이'
    UNION ALL SELECT 'ANIMAL', '펭귄'
) seed
LEFT JOIN nickname_word n ON n.`type` = seed.kind AND n.word = seed.word
WHERE n.id IS NULL;
