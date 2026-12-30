-- 취미, 유머, 기타 카테고리를 추가한다. 기타는 카테고리 뱃지가 없고 올라운더 집계에서도 빠진다.
ALTER TABLE poll
    DROP CHECK ck_poll_category,
    ADD CONSTRAINT ck_poll_category
        CHECK (category IN ('FRIEND', 'LOVE', 'FAMILY', 'SCHOOL', 'WORK', 'DAILY', 'HOBBY', 'HUMOR', 'ETC'));

INSERT INTO badge (id, code, category, name, hint, description)
VALUES (27, 'CATEGORY_HOBBY_30', '카테고리', '덕질 감별사', '좋아하는 건 진심으로', '취미 사연을 30건 판결했어요.'),
       (28, 'CATEGORY_HUMOR_30', '카테고리', '밸런스 장인', '둘 다 싫은데 골라야 한다면', '유머 사연을 30건 판결했어요.');

-- 6개 기준으로 이미 받은 회원도 보므로 개수를 적지 않는다.
UPDATE badge
SET description = '여러 카테고리를 두루 판결했어요.'
WHERE code = 'ALL_CATEGORIES';
