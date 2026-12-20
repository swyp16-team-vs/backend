-- 기존 적립은 이미 표시한 것으로 둬서 배포 직후 과거 적립이 한꺼번에 토스트로 뜨지 않게 한다.
-- DEFAULT TRUE로 추가하면 기존 행은 추가 시점 기본값을 읽으므로 전체 UPDATE 없이 끝나고, 새 행만 FALSE가 된다.
ALTER TABLE point ADD COLUMN is_toasted BOOLEAN NOT NULL DEFAULT TRUE, ALGORITHM=INSTANT;
ALTER TABLE point ALTER COLUMN is_toasted SET DEFAULT FALSE, ALGORITHM=INSTANT;

CREATE INDEX idx_point_member_toasted ON point (member_id, is_toasted) ALGORITHM=INPLACE LOCK=NONE;
