ALTER TABLE subjects ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE;
CREATE TABLE exam_definition_subjects (
    exam_definition_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    PRIMARY KEY (exam_definition_id, subject_id),
    CONSTRAINT fk_eds_exam FOREIGN KEY (exam_definition_id) REFERENCES exam_definitions(id),
    CONSTRAINT fk_eds_subject FOREIGN KEY (subject_id) REFERENCES subjects(id)
);
