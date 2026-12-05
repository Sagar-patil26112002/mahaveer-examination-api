CREATE TABLE ai_platform_token_budgets (
    month_start DATE PRIMARY KEY,
    token_limit BIGINT NOT NULL CHECK (token_limit > 0)
);

CREATE TABLE ai_managed_accounts (
    institute_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    credits_per_question INT NOT NULL CHECK (credits_per_question > 0),
    balance BIGINT NOT NULL DEFAULT 0,
    held BIGINT NOT NULL DEFAULT 0 CHECK (held >= 0),
    CONSTRAINT fk_ai_credit_account FOREIGN KEY (institute_id) REFERENCES institutes(id)
);

CREATE TABLE ai_credit_packs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    credits INT NOT NULL CHECK (credits > 0),
    price_paise BIGINT NOT NULL CHECK (price_paise > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE ai_credit_orders (
    request_id VARCHAR(36) PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    pack_id BIGINT NOT NULL,
    pack_name VARCHAR(100) NOT NULL,
    credits INT NOT NULL,
    price_paise BIGINT NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    gateway_order_id VARCHAR(100) UNIQUE,
    gateway_mode VARCHAR(16),
    gateway_key_id VARCHAR(120),
    payment_id VARCHAR(100) UNIQUE,
    refunded_paise BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_ai_credit_order_account FOREIGN KEY (institute_id) REFERENCES ai_managed_accounts(institute_id),
    CONSTRAINT fk_ai_credit_order_actor FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT fk_ai_credit_order_pack FOREIGN KEY (pack_id) REFERENCES ai_credit_packs(id)
);

CREATE INDEX idx_ai_credit_order_history ON ai_credit_orders (institute_id, created_at);
CREATE INDEX idx_ai_credit_pending_pack ON ai_credit_orders (institute_id, pack_id, state, created_at);

CREATE TABLE ai_credit_gateway_events (
    event_id VARCHAR(120) PRIMARY KEY,
    processed_at TIMESTAMP(6) NOT NULL
);

CREATE TABLE ai_credit_operations (
    request_id VARCHAR(36) PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    credits INT NOT NULL,
    state VARCHAR(20) NOT NULL CHECK (state IN ('RESERVED', 'COMPLETED', 'RELEASED')),
    result_json TEXT,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_ai_credit_operation_account FOREIGN KEY (institute_id) REFERENCES ai_managed_accounts(institute_id),
    CONSTRAINT fk_ai_credit_operation_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE INDEX idx_ai_credit_operations_expiry ON ai_credit_operations (state, created_at);

CREATE TABLE ai_credit_ledger (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    event_key VARCHAR(120) NOT NULL UNIQUE,
    entry_type VARCHAR(20) NOT NULL,
    credits BIGINT NOT NULL,
    note VARCHAR(200) NOT NULL,
    actor_user_id BIGINT,
    recorded_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_ai_credit_ledger_account FOREIGN KEY (institute_id) REFERENCES ai_managed_accounts(institute_id),
    CONSTRAINT fk_ai_credit_ledger_actor FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE INDEX idx_ai_credit_ledger_history ON ai_credit_ledger (institute_id, id);
ALTER TABLE ai_usage_events ADD COLUMN credit_operation_id VARCHAR(36);
UPDATE ai_usage_events SET billing_source = 'MAHAVEER_PROJECT' WHERE billing_source IS NULL;
CREATE INDEX idx_ai_usage_project_time ON ai_usage_events (billing_source, recorded_at);
