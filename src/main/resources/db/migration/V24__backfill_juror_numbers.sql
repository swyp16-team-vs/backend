-- 번호 없는 기타 의견에 배심원 번호를 채운다. 이미 발급된 번호는 바꾸지 않고, 사연별 마지막 번호 뒤에 작성 순서대로 잇는다.
-- 서버가 투표를 받는 동안 실행된다. 투표와 같은 사연 행을 먼저 잠그므로 새 번호와 겹치지 않는다.
-- 번호가 있는 의견은 건너뛰므로 다시 실행해도 결과가 같다.
CREATE TEMPORARY TABLE juror_backfill (
    vote_id       BIGINT NOT NULL,
    poll_id       BIGINT NOT NULL,
    sequence      BIGINT NOT NULL,
    opinion_count BIGINT NOT NULL,
    PRIMARY KEY (vote_id),
    INDEX (poll_id)
);

-- 기본 격리 수준에서는 INSERT ... SELECT가 의견 범위를 잠가, 사연을 잠근 투표와 교착이 난다.
SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
START TRANSACTION;

INSERT INTO juror_backfill (vote_id, poll_id, sequence, opinion_count)
SELECT o.vote_id,
       v.poll_id,
       ROW_NUMBER() OVER (PARTITION BY v.poll_id ORDER BY o.created_at, o.vote_id),
    COUNT(*) OVER (PARTITION BY v.poll_id)
FROM other_opinion o
         JOIN vote v ON v.id = o.vote_id
WHERE o.juror_number IS NULL;

UPDATE poll p
    JOIN (SELECT DISTINCT poll_id, opinion_count FROM juror_backfill) b ON b.poll_id = p.id
    SET p.last_juror_number = p.last_juror_number + b.opinion_count;

UPDATE other_opinion o
    JOIN juror_backfill b ON b.vote_id = o.vote_id
    JOIN poll p ON p.id = b.poll_id
    SET o.poll_id      = b.poll_id,
        o.juror_number = p.last_juror_number - b.opinion_count + b.sequence
WHERE o.juror_number IS NULL;

COMMIT;

DROP TEMPORARY TABLE juror_backfill;
