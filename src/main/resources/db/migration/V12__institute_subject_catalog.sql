ALTER TABLE subjects ADD COLUMN owner_institute_id BIGINT;
ALTER TABLE subjects ADD COLUMN institute_display_name VARCHAR(120);
ALTER TABLE subjects ADD COLUMN institute_normalized_name VARCHAR(120);
ALTER TABLE subjects ADD CONSTRAINT fk_subject_institute
    FOREIGN KEY (owner_institute_id) REFERENCES institutes(id);
ALTER TABLE subjects ADD CONSTRAINT uk_institute_subject_name
    UNIQUE (owner_institute_id, institute_normalized_name);
