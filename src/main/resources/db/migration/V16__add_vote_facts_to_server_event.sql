-- 판결 뱃지는 사연이 삭제돼도 판정할 수 있게 투표 사실을 이벤트에 남긴다. 투표 이벤트가 아니면 NULL이다.
ALTER TABLE server_event
    ADD COLUMN read_full       BOOLEAN NULL,
    ADD COLUMN reason_selected BOOLEAN NULL,
    ADD COLUMN other_opinion   BOOLEAN NULL,
    ADD INDEX idx_server_event_member_type_time (member_id, event_type, occurred_at);

-- 이 열이 생기기 전에 기록된 로그인 투표 이벤트를 원본 투표로 채운다. 사연이 이미 물리 삭제돼 투표가 없으면 NULL로 남는다.
UPDATE server_event e
    JOIN vote v ON v.id = e.vote_id
    JOIN poll p ON p.id = v.poll_id
SET e.category        = p.category,
    e.read_full       = v.read_full,
    e.reason_selected = EXISTS (SELECT 1 FROM vote_reason_option r WHERE r.vote_id = v.id),
    e.other_opinion   = EXISTS (SELECT 1 FROM other_opinion o WHERE o.vote_id = v.id)
WHERE e.event_type = 'VOTE_SUBMITTED'
  AND e.category IS NULL;
