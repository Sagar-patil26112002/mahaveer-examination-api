-- Seed demo external products and initial published questions for immediate Swagger & UI testing
INSERT INTO external_products_plans (title, product_type, exam_code, price_inr, validity_days)
VALUES
    ('NEET UG Grand Mock Test #04 (Single Test)', 'SINGLE_MOCK', 'NEET', 149.00, 30),
    ('JEE Main 2026 Complete Ranker Test Series', 'TEST_SERIES', 'JEE_MAIN', 999.00, 180),
    ('Mahaveer Pro Annual Pass (NEET + JEE + MHT-CET)', 'YEARLY_SUBSCRIPTION', 'NEET', 2499.00, 365);
