-- 보유 기간이 지난 기록을 찾을 때 지울 것이 없어도 테이블 전체를 읽지 않게 한다.
CREATE INDEX idx_ai_call_requested_at ON ai_call (requested_at);
CREATE INDEX idx_report_created_at ON report (created_at);
