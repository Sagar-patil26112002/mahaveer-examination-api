ALTER TABLE test_attempts ADD COLUMN draft_answers TEXT;
ALTER TABLE test_attempts ADD COLUMN editor_id VARCHAR(36);
CREATE INDEX idx_attempt_resume ON test_attempts (user_id, test_id, status, expires_at);
