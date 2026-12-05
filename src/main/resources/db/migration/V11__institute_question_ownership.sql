ALTER TABLE questions ADD COLUMN owner_institute_id BIGINT;
ALTER TABLE questions ADD CONSTRAINT fk_q_institute FOREIGN KEY (owner_institute_id) REFERENCES institutes(id);
CREATE INDEX idx_questions_institute_status ON questions (owner_institute_id, qa_status);
