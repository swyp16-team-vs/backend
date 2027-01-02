-- 사연별 공개 의견 수와 최신순 조회가 다른 사연의 의견까지 읽지 않게 한다.
CREATE INDEX idx_other_opinion_poll_public ON other_opinion (poll_id, visibility, created_at, vote_id);
