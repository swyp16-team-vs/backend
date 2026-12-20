-- 출시 지표 집계에서 뺄 테스트 기기. 운영에서 SQL로 직접 표시한다.
ALTER TABLE device
    ADD COLUMN test_device BOOLEAN NOT NULL DEFAULT FALSE;

-- VOTE_CAST 이벤트 전용. 다른 이벤트는 NULL이다.
ALTER TABLE server_event
    ADD COLUMN input_mode   VARCHAR(16) NULL,
    ADD COLUMN share_inflow BOOLEAN     NULL;

-- 이 버전 전에 들어온 투표를 VOTE_CAST로 채운다. 공유 유입은 공유자 본인 투표를 뺀다.
-- 롤링 배포 중 옛 서버가 받은 투표도 채울 수 있게 다시 실행해도 같은 결과가 되도록 쓴다.
INSERT INTO server_event (member_id, device_id, vote_id, poll_id, event_type, idempotency_key,
                          category, input_mode, share_inflow, occurred_at)
SELECT v.member_id,
       v.device_id,
       v.id,
       v.poll_id,
       'VOTE_CAST',
       CONCAT('vote-cast:', v.id),
       p.category,
       v.input_mode,
       s.id IS NOT NULL
           AND s.sharer_device_id <> v.device_id
           AND NOT (v.member_id IS NOT NULL AND v.member_id <=> s.sharer_member_id),
       v.created_at
FROM vote v
         JOIN poll p ON p.id = v.poll_id
         LEFT JOIN share_link s ON s.id = v.share_link_id
WHERE NOT EXISTS (SELECT 1 FROM server_event e WHERE e.vote_id = v.id AND e.event_type = 'VOTE_CAST');

-- 이 버전 전의 패스를 기기, 사연당 한 건으로 채운다. 시각은 마지막 패스 시각이라 근사값이다.
INSERT INTO server_event (device_id, poll_id, event_type, idempotency_key, category, occurred_at)
SELECT pp.device_id,
       pp.poll_id,
       'PASS',
       CONCAT('pass:', pp.device_id, ':', pp.poll_id),
       p.category,
       pp.last_passed_at
FROM poll_pass pp
         JOIN poll p ON p.id = pp.poll_id
WHERE NOT EXISTS (SELECT 1
                  FROM server_event e
                  WHERE e.idempotency_key = CONCAT('pass:', pp.device_id, ':', pp.poll_id));
