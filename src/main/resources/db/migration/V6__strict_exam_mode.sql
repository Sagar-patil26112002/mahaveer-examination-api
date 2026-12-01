ALTER TABLE tests ADD COLUMN strict_mode BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE test_attempts ADD COLUMN strict_violations INT NOT NULL DEFAULT 0;
ALTER TABLE exam_attempt_events ADD COLUMN client_event_id VARCHAR(36);
CREATE UNIQUE INDEX ux_exam_event_client ON exam_attempt_events (attempt_id, client_event_id);
