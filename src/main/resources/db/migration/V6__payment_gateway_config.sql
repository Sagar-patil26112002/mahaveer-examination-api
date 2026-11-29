CREATE TABLE payment_gateway_configs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    provider VARCHAR(40) NOT NULL DEFAULT 'TEST_SANDBOX',
    mode VARCHAR(20) NOT NULL DEFAULT 'TEST',
    key_id VARCHAR(190),
    key_secret VARCHAR(255),
    webhook_secret VARCHAR(255),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

INSERT INTO payment_gateway_configs (provider, mode, key_id, key_secret, webhook_secret, is_active)
VALUES ('TEST_SANDBOX', 'TEST', 'sbx_test_mahaveer_2026', 'sbx_secret_mahaveer_2026', 'sbx_whsec_mahaveer_2026', TRUE);
