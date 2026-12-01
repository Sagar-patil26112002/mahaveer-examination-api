ALTER TABLE tests ADD COLUMN shuffle_questions BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE tests ADD COLUMN shuffle_choices BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE questions ADD COLUMN keep_choice_order BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE test_attempts ADD COLUMN shuffle_seed BIGINT;
ALTER TABLE test_attempts ADD COLUMN draft_saved_at TIMESTAMP NULL;
ALTER TABLE tests ADD COLUMN record_activity BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE exam_attempt_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    attempt_id BIGINT NOT NULL,
    event_type VARCHAR(25) NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_exam_event_attempt FOREIGN KEY (attempt_id) REFERENCES test_attempts(id)
);
CREATE INDEX idx_exam_event_attempt ON exam_attempt_events (attempt_id, id);
