-- 01. src/main/resources/db/migration/V11__alter_member_withdrawal.sql

-- 기존 회원은 보너스 지급 이력과 별개로 기본 자격을 유지한다.
ALTER TABLE `member`
    ADD COLUMN first_bonus_eligible BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE withdrawal_guard
    ADD COLUMN unlinked_at DATETIME(6) NULL,
    ADD COLUMN retry_count INT NOT NULL DEFAULT 0;

-- 기존 처리기는 미완료 행의 next_retry_at을 비워 연결 해제를 표시했다.
UPDATE withdrawal_guard
SET unlinked_at = requested_at,
    next_retry_at = UTC_TIMESTAMP(6)
WHERE member_id IS NOT NULL
  AND requested_at IS NOT NULL
  AND completed_at IS NULL
  AND next_retry_at IS NULL;
