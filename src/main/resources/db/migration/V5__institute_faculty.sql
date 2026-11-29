CREATE TABLE institute_faculty (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    subject_specialty VARCHAR(120),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_faculty_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_faculty_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT uk_institute_faculty UNIQUE (institute_id, user_id)
);
