-- 뱃지 26종을 등록한다. 프론트가 id로 이미지를 매핑하므로 id를 고정한다.
ALTER TABLE badge
    ADD CONSTRAINT uk_badge_code UNIQUE (code);

INSERT INTO badge (id, code, category, name, hint, description)
SELECT seed.id, seed.code, seed.category, seed.name, seed.hint, seed.description
FROM (
    SELECT 1 AS id, 'FIRST_VOTE' AS code, '시작' AS category, '첫 판결' AS name, '모든 배심원의 시작' AS hint, '첫 판결을 내렸어요.' AS description
    UNION ALL SELECT 2, 'FIRST_POLL', '시작', '첫 사연', '이번엔 내가 물어볼 차례', '첫 사연을 올렸어요.'
    UNION ALL SELECT 3, 'FIRST_SHARE', '시작', '첫 공유', '혼자 보기 아까운 사연', '판결 링크를 처음 공유했어요.'
    UNION ALL SELECT 4, 'VOTE_STREAK_5', '몰입', '몰입 배심원', '멈출 수가 없어', '쉬지 않고 5건을 연속으로 판결했어요.'
    UNION ALL SELECT 5, 'VOTES_100', '몰입', '열혈 배심원', '세 자릿수의 무게', '판결 100건을 달성했어요.'
    UNION ALL SELECT 6, 'VOTES_500', '몰입', '백전노장', '산전수전 다 겪은 판사', '판결 500건을 달성했어요.'
    UNION ALL SELECT 7, 'REASON_10', '성실', '근거 장인', '판결엔 이유가 있다', '이유를 골라 10번 판결했어요.'
    UNION ALL SELECT 8, 'FULL_READ_8', '성실', '꼼꼼 배심원', '끝까지 읽는 사람', '사연을 끝까지 읽고 8번 판결했어요.'
    UNION ALL SELECT 9, 'OPINION_10', '성실', '한마디 장인', '선택지로는 부족해', '기타 의견을 10번 남겼어요.'
    UNION ALL SELECT 10, 'MINORITY_5', '관점', '용기 있는 한 표', '모두가 아니라고 해도', '마감 기준 소수 의견에 5번 섰어요.'
    UNION ALL SELECT 11, 'MAJORITY_10', '관점', '민심 리더', '민심을 읽는 눈', '마감 기준 다수와 같은 편에 10번 섰어요.'
    UNION ALL SELECT 12, 'BALANCE_3', '관점', '균형 감각', '어느 쪽도 기울지 않게', '5:5 판결을 3번 했어요.'
    UNION ALL SELECT 13, 'AI_AGREE_10', 'AI', 'AI와 통한 사이', '기계와 마음이 통했다', 'AI 판결과 같은 쪽에 10번 섰어요.'
    UNION ALL SELECT 14, 'AI_DISAGREE_10', 'AI', 'AI에 맞선 배심원', '사람만 아는 것이 있다', 'AI 판결과 다른 쪽에 10번 섰어요.'
    UNION ALL SELECT 15, 'CATEGORY_FRIEND_30', '카테고리', '우정 지킴이', '친구 사이 일이라면', '우정 사연을 30건 판결했어요.'
    UNION ALL SELECT 16, 'CATEGORY_LOVE_30', '카테고리', '연애박사', '연애 상담은 나에게', '연애 사연을 30건 판결했어요.'
    UNION ALL SELECT 17, 'CATEGORY_FAMILY_30', '카테고리', '가족 상담가', '집안일은 집 밖에서', '가족 사연을 30건 판결했어요.'
    UNION ALL SELECT 18, 'CATEGORY_SCHOOL_30', '카테고리', '학교 반장', '교실의 평화', '학교 사연을 30건 판결했어요.'
    UNION ALL SELECT 19, 'CATEGORY_WORK_30', '카테고리', '직장 멘토', '회사 일, 남 일 같지 않아', '직장 사연을 30건 판결했어요.'
    UNION ALL SELECT 20, 'CATEGORY_DAILY_30', '카테고리', '일상 결정러', '점심 메뉴의 신', '일상 사연을 30건 판결했어요.'
    UNION ALL SELECT 21, 'ALL_CATEGORIES', '카테고리', '올라운더', '가리는 사연이 없다', '6개 카테고리를 모두 판결했어요.'
    UNION ALL SELECT 22, 'ATTENDANCE_STREAK_7', '출석', '개근 배심원', '하루도 빠짐없이', '7일 연속 출석했어요.'
    UNION ALL SELECT 23, 'DAWN_VOTES_10', '출석', '새벽 판사', '잠 못 드는 밤의 재판', '새벽에 10건을 판결했어요.'
    UNION ALL SELECT 24, 'POPULAR_POLL_30', '글쓴이', '인기 사연가', '모두가 궁금해한 이야기', '내 사연이 30표를 받았어요.'
    UNION ALL SELECT 25, 'SHARE_INFLOW_10', '글쓴이', '공유 메신저', '배심원을 모셔 온 사람', '내가 공유한 링크로 10표가 들어왔어요.'
    UNION ALL SELECT 26, 'POLLS_5', '글쓴이', '고민 많은 사람', '물어볼 게 많은 요즘', '사연을 5개 올렸어요.'
) seed
WHERE NOT EXISTS (SELECT 1 FROM badge b WHERE b.id = seed.id);
