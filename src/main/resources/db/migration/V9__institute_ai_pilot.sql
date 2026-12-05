CREATE TABLE institute_ai_connections (
    institute_id BIGINT PRIMARY KEY,
    provider VARCHAR(40) NOT NULL,
    project_id VARCHAR(80) NOT NULL,
    location VARCHAR(40) NOT NULL,
    service_account VARCHAR(200) NOT NULL,
    model VARCHAR(120) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_institute_ai_connection FOREIGN KEY (institute_id) REFERENCES institutes(id)
);

CREATE TABLE institute_ai_software_prices (
    institute_id BIGINT PRIMARY KEY,
    monthly_fee_paise BIGINT NOT NULL,
    CONSTRAINT fk_institute_ai_price FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT chk_institute_ai_fee CHECK (monthly_fee_paise BETWEEN 0 AND 999999999999)
);

ALTER TABLE ai_usage_events ADD COLUMN billing_source VARCHAR(40);
ALTER TABLE ai_usage_events ADD COLUMN provider VARCHAR(40);
ALTER TABLE ai_usage_events ADD COLUMN provider_project_id VARCHAR(80);

ALTER TABLE institute_invoices ADD COLUMN invoice_type VARCHAR(30) NOT NULL DEFAULT 'PER_STUDENT';
