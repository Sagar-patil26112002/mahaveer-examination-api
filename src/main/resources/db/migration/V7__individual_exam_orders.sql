ALTER TABLE external_orders MODIFY COLUMN product_id BIGINT NULL;
ALTER TABLE external_orders ADD COLUMN test_id BIGINT;
ALTER TABLE external_orders ADD COLUMN checkout_key_id VARCHAR(120);
ALTER TABLE external_orders ADD CONSTRAINT fk_eo_test FOREIGN KEY (test_id) REFERENCES tests(id);
ALTER TABLE external_orders ADD CONSTRAINT chk_eo_purchase_target CHECK (
    (product_id IS NOT NULL AND test_id IS NULL) OR (product_id IS NULL AND test_id IS NOT NULL)
);
CREATE INDEX idx_eo_individual_checkout ON external_orders (user_id, test_id, status);
