CREATE TABLE ai_usage_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    institute_id BIGINT,
    actor_role VARCHAR(40) NOT NULL,
    feature VARCHAR(40) NOT NULL,
    model VARCHAR(150),
    input_tokens BIGINT,
    output_tokens BIGINT,
    total_tokens BIGINT,
    recorded_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_ai_usage_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ai_usage_institute FOREIGN KEY (institute_id) REFERENCES institutes(id)
);

CREATE INDEX idx_ai_usage_recorded ON ai_usage_events (recorded_at);
CREATE INDEX idx_ai_usage_institute_recorded ON ai_usage_events (institute_id, recorded_at);

CREATE TABLE ai_institute_allowances (
    institute_id BIGINT PRIMARY KEY,
    monthly_tokens BIGINT NOT NULL,
    CONSTRAINT fk_ai_allowance_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT chk_ai_allowance_positive CHECK (monthly_tokens > 0)
);
