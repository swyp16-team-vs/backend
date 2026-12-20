-- 출시 지표 집계. 운영 DB에서 같은 세션으로 위에서부터 실행한다.
-- 시각은 UTC로 저장돼 있고 기간은 KST로 정한다. 주는 월~일이다.
-- 테스트 기기(device.test_device)의 행동과 테스트 기기가 올린 사연에 들어온 투표는 뺀다.

-- 기간 (KST, 끝은 포함하지 않음)
SET @from_kst = '2026-12-14 00:00:00';
SET @to_kst = '2026-12-21 00:00:00';

SET @from_utc = TIMESTAMP(@from_kst) - INTERVAL 9 HOUR;
SET @to_utc = TIMESTAMP(@to_kst) - INTERVAL 9 HOUR;

-- 주간 판결 수 (북극성). 로그인 여부와 관계없이 투표마다 VOTE_CAST 한 건이다.
SELECT COUNT(*) AS weekly_votes
FROM server_event e
         LEFT JOIN device d ON d.id = e.device_id
WHERE e.event_type = 'VOTE_CAST'
  AND e.occurred_at >= @from_utc AND e.occurred_at < @to_utc
  AND COALESCE(d.test_device, FALSE) = FALSE
  AND NOT EXISTS (SELECT 1
                  FROM server_event c
                           JOIN device cd ON cd.id = c.device_id
                  WHERE c.event_type = 'POLL_CREATED' AND c.poll_id = e.poll_id AND cd.test_device);

-- 주간 등록 사연 수. 삭제한 사연도 센다.
SELECT COUNT(*) AS weekly_polls
FROM server_event e
         LEFT JOIN device d ON d.id = e.device_id
WHERE e.event_type = 'POLL_CREATED'
  AND e.occurred_at >= @from_utc AND e.occurred_at < @to_utc
  AND COALESCE(d.test_device, FALSE) = FALSE;

-- 사연당 평균 투표 수. 기간 안에 등록한 사연에 지금까지 들어온 투표 수의 평균이다.
SELECT ROUND(AVG(votes), 1) AS avg_votes_per_poll
FROM (SELECT (SELECT COUNT(*)
              FROM server_event v
                       LEFT JOIN device vd ON vd.id = v.device_id
              WHERE v.event_type = 'VOTE_CAST' AND v.poll_id = e.poll_id
                AND COALESCE(vd.test_device, FALSE) = FALSE) AS votes
      FROM server_event e
               LEFT JOIN device d ON d.id = e.device_id
      WHERE e.event_type = 'POLL_CREATED'
        AND e.occurred_at >= @from_utc AND e.occurred_at < @to_utc
        AND e.poll_id IS NOT NULL
        AND COALESCE(d.test_device, FALSE) = FALSE) per_poll;

-- 링크 유입 투표 비율(%). 공유자 본인 투표는 유입에서 뺀다.
SELECT ROUND(100 * COALESCE(SUM(e.share_inflow), 0) / NULLIF(COUNT(*), 0), 1) AS share_inflow_rate
FROM server_event e
         LEFT JOIN device d ON d.id = e.device_id
WHERE e.event_type = 'VOTE_CAST'
  AND e.occurred_at >= @from_utc AND e.occurred_at < @to_utc
  AND COALESCE(d.test_device, FALSE) = FALSE
  AND NOT EXISTS (SELECT 1
                  FROM server_event c
                           JOIN device cd ON cd.id = c.device_id
                  WHERE c.event_type = 'POLL_CREATED' AND c.poll_id = e.poll_id AND cd.test_device);

-- 패스 수. 기기와 사연당 한 건이다.
SELECT COUNT(*) AS weekly_passes
FROM server_event e
         LEFT JOIN device d ON d.id = e.device_id
WHERE e.event_type = 'PASS'
  AND e.occurred_at >= @from_utc AND e.occurred_at < @to_utc
  AND COALESCE(d.test_device, FALSE) = FALSE;

-- ---------------------------------------------------------------------------
-- 운영 작업 (집계 때마다 실행하지 않는다)
--
-- 1) 테스트 기기 표시: UT 참가자나 테스트 계정의 회원 id로 그 회원이 쓴 기기를 모두 표시한다.
--    로그인 전 익명 판결도 같은 기기라 함께 빠진다.
--
--    SET @member_id = 0;
--    UPDATE device SET test_device = TRUE
--    WHERE id IN (SELECT device_id FROM refresh_token WHERE member_id = @member_id
--                 UNION SELECT device_id FROM vote WHERE member_id = @member_id
--                 UNION SELECT device_id FROM server_event WHERE member_id = @member_id AND device_id IS NOT NULL);
--
-- 2) 배포 직후 보정: 롤링 배포 중 옛 서버가 받은 투표와 패스는 이벤트가 없다.
--    V19__add_launch_metrics.sql의 INSERT 두 개를 그대로 다시 실행한다. 이미 있는 행은 건너뛴다.
