-- Initial schema for the first release.
-- Mahaveer Edutech: Phase 1 Core Schema (Dual-Customer Architecture)
-- Strictly separates Institute (B2B) and External Student (B2C) workflows
-- while sharing curriculum, centralized question bank, and exam engine.

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(190) NOT NULL UNIQUE,
    phone VARCHAR(30) UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(160) NOT NULL,
    primary_role VARCHAR(40) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE institutes (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    city VARCHAR(120) NOT NULL,
    primary_admin_user_id BIGINT,
    status VARCHAR(40) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    pricing_model VARCHAR(40) NOT NULL DEFAULT 'PER_STUDENT',
    seat_limit INT NOT NULL DEFAULT 100,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_institutes_admin FOREIGN KEY (primary_admin_user_id) REFERENCES users(id)
);

CREATE TABLE institute_branches (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    name VARCHAR(160) NOT NULL,
    city VARCHAR(120),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_branches_institute FOREIGN KEY (institute_id) REFERENCES institutes(id)
);

CREATE TABLE institute_user_roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    branch_id BIGINT,
    role_name VARCHAR(40) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_inst_user_role UNIQUE (institute_id, user_id, role_name),
    CONSTRAINT fk_iur_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_iur_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_iur_branch FOREIGN KEY (branch_id) REFERENCES institute_branches(id)
);

CREATE TABLE student_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    board_name VARCHAR(100),
    class_level VARCHAR(50),
    target_exam_code VARCHAR(60),
    guardian_phone VARCHAR(30),
    CONSTRAINT fk_sp_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE institute_enrollments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    branch_id BIGINT,
    user_id BIGINT NOT NULL,
    academic_year VARCHAR(20) NOT NULL,
    course_name VARCHAR(120),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    enrolled_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_inst_student_year UNIQUE (institute_id, user_id, academic_year),
    CONSTRAINT fk_ie_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_ie_branch FOREIGN KEY (branch_id) REFERENCES institute_branches(id),
    CONSTRAINT fk_ie_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE batches (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    branch_id BIGINT,
    name VARCHAR(160) NOT NULL,
    target_exam_code VARCHAR(60) NOT NULL,
    academic_year VARCHAR(20) NOT NULL,
    seat_cap INT NOT NULL DEFAULT 100,
    teacher_user_id BIGINT,
    is_archived BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_batches_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_batches_branch FOREIGN KEY (branch_id) REFERENCES institute_branches(id),
    CONSTRAINT fk_batches_teacher FOREIGN KEY (teacher_user_id) REFERENCES users(id)
);

CREATE TABLE batch_students (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT NOT NULL,
    enrollment_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_batch_enrollment UNIQUE (batch_id, enrollment_id),
    CONSTRAINT fk_bs_batch FOREIGN KEY (batch_id) REFERENCES batches(id),
    CONSTRAINT fk_bs_enrollment FOREIGN KEY (enrollment_id) REFERENCES institute_enrollments(id)
);

CREATE TABLE external_customer_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    verified_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ecp_user FOREIGN KEY (user_id) REFERENCES users(id)
);

-- Extensible Exam Tracks & Curriculum
CREATE TABLE exam_definitions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    category VARCHAR(80) NOT NULL,
    description TEXT,
    default_correct_marks DECIMAL(5,2) NOT NULL DEFAULT 4.00,
    default_incorrect_marks DECIMAL(5,2) NOT NULL DEFAULT -1.00,
    default_duration_minutes INT NOT NULL DEFAULT 60,
    subjects_csv VARCHAR(500),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_user_id BIGINT,
    CONSTRAINT fk_ed_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id)
);

CREATE TABLE subjects (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL UNIQUE
);

CREATE TABLE questions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    subject_id BIGINT NOT NULL,
    class_level VARCHAR(50) NOT NULL,
    chapter VARCHAR(180) NOT NULL,
    topic VARCHAR(180) NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    practice_only BOOLEAN NOT NULL DEFAULT FALSE,
    is_pyq BOOLEAN NOT NULL DEFAULT FALSE,
    pyq_tag VARCHAR(80),
    source_ref VARCHAR(200),
    qa_status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    stem TEXT NOT NULL,
    diagram_url VARCHAR(500),
    correct_option VARCHAR(1) NOT NULL,
    explanation TEXT NOT NULL,
    created_by_user_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_q_subject FOREIGN KEY (subject_id) REFERENCES subjects(id),
    CONSTRAINT fk_q_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id)
);

CREATE TABLE question_options (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    option_key VARCHAR(1) NOT NULL,
    option_text TEXT NOT NULL,
    CONSTRAINT uq_q_opt UNIQUE (question_id, option_key),
    CONSTRAINT fk_qo_question FOREIGN KEY (question_id) REFERENCES questions(id)
);

CREATE TABLE question_mappings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    board_name VARCHAR(100) NOT NULL,
    class_level VARCHAR(50) NOT NULL,
    exam_code VARCHAR(60) NOT NULL,
    CONSTRAINT fk_qm_question FOREIGN KEY (question_id) REFERENCES questions(id)
);

-- Shared Exam Engine
CREATE TABLE tests (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(220) NOT NULL,
    subtitle VARCHAR(300),
    exam_code VARCHAR(60) NOT NULL,
    category VARCHAR(40) NOT NULL,
    duration_minutes INT NOT NULL,
    correct_marks DECIMAL(5,2) NOT NULL DEFAULT 4.00,
    incorrect_marks DECIMAL(5,2) NOT NULL DEFAULT -1.00,
    unattempted_marks DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    access_scope VARCHAR(40) NOT NULL,
    price_inr DECIMAL(10,2),
    attempt_limit INT NOT NULL DEFAULT 1,
    owner_institute_id BIGINT,
    created_by_user_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_t_institute FOREIGN KEY (owner_institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_t_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id)
);

CREATE TABLE test_questions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    test_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    sort_order INT NOT NULL,
    CONSTRAINT uq_tq UNIQUE (test_id, question_id),
    CONSTRAINT fk_tq_test FOREIGN KEY (test_id) REFERENCES tests(id),
    CONSTRAINT fk_tq_question FOREIGN KEY (question_id) REFERENCES questions(id)
);

-- Commercial & Entitlement Boundaries
CREATE TABLE institute_pricing_plans (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    pricing_model VARCHAR(40) NOT NULL,
    unit_price_inr DECIMAL(12,2) NOT NULL,
    seat_limit INT NOT NULL,
    validity_days INT NOT NULL DEFAULT 30
);

CREATE TABLE external_products_plans (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    product_type VARCHAR(40) NOT NULL,
    exam_code VARCHAR(60) NOT NULL,
    price_inr DECIMAL(12,2) NOT NULL,
    validity_days INT NOT NULL DEFAULT 30
);

CREATE TABLE institute_subscriptions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    institute_id BIGINT NOT NULL,
    plan_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    valid_from TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    valid_until TIMESTAMP NOT NULL,
    CONSTRAINT fk_is_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_is_plan FOREIGN KEY (plan_id) REFERENCES institute_pricing_plans(id)
);

CREATE TABLE external_subscriptions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    valid_from TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    valid_until TIMESTAMP NOT NULL,
    CONSTRAINT fk_es_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_es_product FOREIGN KEY (product_id) REFERENCES external_products_plans(id)
);

CREATE TABLE institute_invoices (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    invoice_number VARCHAR(60) NOT NULL UNIQUE,
    gateway_order_id VARCHAR(64) UNIQUE,
    institute_id BIGINT NOT NULL,
    billing_period VARCHAR(100) NOT NULL,
    eligible_students INT NOT NULL DEFAULT 0,
    amount_inr DECIMAL(12,2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    issued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ii_institute FOREIGN KEY (institute_id) REFERENCES institutes(id)
);

CREATE TABLE external_orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_number VARCHAR(60) NOT NULL UNIQUE,
    gateway_order_id VARCHAR(64) UNIQUE,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    amount_inr DECIMAL(12,2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_eo_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_eo_product FOREIGN KEY (product_id) REFERENCES external_products_plans(id)
);

CREATE TABLE payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    payer_type VARCHAR(30) NOT NULL,
    payer_id BIGINT NOT NULL,
    invoice_id BIGINT,
    external_order_id BIGINT,
    gateway_ref VARCHAR(120) UNIQUE,
    amount_inr DECIMAL(12,2) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_pay_invoice FOREIGN KEY (invoice_id) REFERENCES institute_invoices(id),
    CONSTRAINT fk_pay_order FOREIGN KEY (external_order_id) REFERENCES external_orders(id)
);

CREATE TABLE exam_entitlements (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id BIGINT NOT NULL,
    test_id BIGINT,
    exam_code VARCHAR(60),
    attempt_limit INT NOT NULL DEFAULT 1,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    valid_until TIMESTAMP NULL,
    CONSTRAINT fk_ee_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ee_test FOREIGN KEY (test_id) REFERENCES tests(id)
);

CREATE TABLE exam_assignments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    test_id BIGINT NOT NULL,
    institute_id BIGINT NOT NULL,
    batch_id BIGINT,
    due_until TIMESTAMP NULL,
    CONSTRAINT fk_ea_test FOREIGN KEY (test_id) REFERENCES tests(id),
    CONSTRAINT fk_ea_institute FOREIGN KEY (institute_id) REFERENCES institutes(id),
    CONSTRAINT fk_ea_batch FOREIGN KEY (batch_id) REFERENCES batches(id)
);

CREATE TABLE test_attempts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    test_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    entitlement_id BIGINT,
    assignment_id BIGINT,
    status VARCHAR(30) NOT NULL DEFAULT 'IN_PROGRESS',
    score DECIMAL(7,2) NOT NULL DEFAULT 0.00,
    max_score DECIMAL(7,2) NOT NULL DEFAULT 0.00,
    correct_count INT NOT NULL DEFAULT 0,
    incorrect_count INT NOT NULL DEFAULT 0,
    unattempted_count INT NOT NULL DEFAULT 0,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    submitted_at TIMESTAMP NULL,
    CONSTRAINT fk_ta_test FOREIGN KEY (test_id) REFERENCES tests(id),
    CONSTRAINT fk_ta_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ta_entitlement FOREIGN KEY (entitlement_id) REFERENCES exam_entitlements(id),
    CONSTRAINT fk_ta_assignment FOREIGN KEY (assignment_id) REFERENCES exam_assignments(id)
);

CREATE TABLE student_answers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    selected_option VARCHAR(1),
    palette_state VARCHAR(40) NOT NULL DEFAULT 'NOT_VISITED',
    time_spent_sec INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_sa_attempt_q UNIQUE (attempt_id, question_id),
    CONSTRAINT fk_sa_attempt FOREIGN KEY (attempt_id) REFERENCES test_attempts(id),
    CONSTRAINT fk_sa_question FOREIGN KEY (question_id) REFERENCES questions(id)
);

CREATE TABLE bookmarks (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_bm UNIQUE (user_id, question_id),
    CONSTRAINT fk_bm_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_bm_question FOREIGN KEY (question_id) REFERENCES questions(id)
);

CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT,
    actor_role VARCHAR(40) NOT NULL,
    action_type VARCHAR(80) NOT NULL,
    scope VARCHAR(40) NOT NULL,
    detail TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_inst_enroll_user ON institute_enrollments(user_id);
CREATE INDEX idx_entitlements_user_status ON exam_entitlements(user_id, status);
CREATE INDEX idx_audit_created ON audit_logs(created_at);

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
