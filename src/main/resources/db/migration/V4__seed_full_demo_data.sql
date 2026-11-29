-- V4: Seed full centralized Question Bank, Tests, Institutes, Batches, Invoices, and Audit Logs into MySQL

-- 1. Questions (using subject IDs from V2: 1=Physics, 2=Chemistry, 3=Biology, 4=Mathematics, 5=Quantitative Aptitude)
INSERT INTO questions (code, subject_id, class_level, chapter, topic, difficulty, is_pyq, pyq_tag, source_ref, qa_status, stem, correct_option, explanation)
VALUES
    ('PHY-11-NLM-014', 1, 'Class 11', 'Laws of Motion', 'Newton''s Second Law on Inclined Plane', 'MEDIUM', TRUE, 'NEET 2023', 'NCERT Class 11 Ch.5 / NTA Archive', 'PUBLISHED',
     'A block of mass $m = 4\\text{ kg}$ slides down a smooth inclined plane of angle $\\theta = 30^\\circ$. Taking $g = 10\\text{ m/s}^2$, what is the acceleration of the block along the incline?',
     'B', 'On a smooth incline, $a = g\\sin 30^\\circ = 10 \\times 0.5 = 5.0\\text{ m/s}^2$.'),
    ('PHY-12-CE-028', 1, 'Class 12', 'Current Electricity', 'Balanced Wheatstone Bridge', 'EASY', TRUE, 'MHT-CET 2024', 'HSC Textbook Ch.9 / CET Cell', 'PUBLISHED',
     'In a balanced Wheatstone bridge, galvanometer $G$ shows zero deflection when $P = 4\\,\\Omega$, $Q = 6\\,\\Omega$, and $R = 8\\,\\Omega$. Find the unknown resistance $S$.',
     'B', 'Using $\\frac{P}{Q} = \\frac{R}{S}$, we get $S = \\frac{8 \\times 6}{4} = 12\\,\\Omega$.'),
    ('PHY-11-KIN-009', 1, 'Class 11', 'Motion in a Plane', 'Projectile Range & Maximum Height', 'MEDIUM', TRUE, 'JEE Main 2024', 'NTA JEE Main Jan Shift 1', 'PUBLISHED',
     'A projectile is launched from ground level with speed $u = 20\\text{ m/s}$ at $\\theta = 45^\\circ$. Using $g = 10\\text{ m/s}^2$, calculate horizontal range $R$ and max height $H_{\\max}$.',
     'A', '$R = \\frac{u^2 \\sin(2\\theta)}{g} = 40\\text{ m}$ and $H_{\\max} = \\frac{u^2 \\sin^2\\theta}{2g} = 10\\text{ m}$.'),
    ('CHE-11-EQM-011', 2, 'Class 11', 'Chemical Equilibrium', 'Relation between Kp and Kc', 'MEDIUM', TRUE, 'NEET 2022', 'NCERT Class 11 Equilibrium', 'PUBLISHED',
     'For the gaseous equilibrium $\\text{N}_2(g) + 3\\text{H}_2(g) \\rightleftharpoons 2\\text{NH}_3(g)$, which expression correctly relates $K_p$ and $K_c$ at temperature $T$?',
     'B', 'Using $K_p = K_c(RT)^{\\Delta n_g}$ with $\\Delta n_g = 2 - 4 = -2$, $K_p = K_c(RT)^{-2}$.'),
    ('CHE-12-ELC-034', 2, 'Class 12', 'Electrochemistry', 'Nernst Equation & Cell EMF', 'HARD', TRUE, 'JEE Main 2023', 'NCERT Class 12 Electrochemistry', 'PUBLISHED',
     'For $\\text{Zn}(s)|\\text{Zn}^{2+}(0.1\\text{ M}) \\parallel \\text{Cu}^{2+}(1.0\\text{ M})|\\text{Cu}(s)$ at $298\\text{ K}$ with $E^\\circ_{\\text{cell}} = 1.10\\text{ V}$, calculate $E_{\\text{cell}}$.',
     'C', '$E_{\\text{cell}} = 1.10 - 0.03\\log(0.1) = 1.13\\text{ V}$.'),
    ('BIO-11-CC-019', 3, 'Class 11', 'Cell Cycle and Cell Division', 'DNA Content during S-Phase', 'EASY', TRUE, 'NEET 2023', 'NCERT Class 11 Ch.10', 'PUBLISHED',
     'If a diploid cell has $2n = 16$ chromosomes and $2C$ DNA content at $G_1$ phase, what will be the chromosome number and DNA content after $S$-phase?',
     'A', 'During $S$-phase DNA doubles from $2C$ to $4C$ while chromosome number remains $16$.'),
    ('MAT-12-CAL-021', 4, 'Class 12', 'Definite Integration', 'King''s Property Evaluation', 'MEDIUM', TRUE, 'JEE Main 2024', 'NTA JEE Main Archive', 'PUBLISHED',
     'Evaluate $I = \\int_0^{\\pi/2} \\frac{\\sqrt{\\sin x}}{\\sqrt{\\sin x} + \\sqrt{\\cos x}}\\,dx$.',
     'B', 'Applying King''s property, $2I = \\pi/2 \\implies I = \\pi/4$.'),
    ('APT-CUET-QA-003', 5, 'General', 'Time, Speed & Distance', 'Average Speed', 'EASY', TRUE, 'CUET GT 2024', 'NTA CUET General Test Archive', 'PUBLISHED',
     'A train travels $120\\text{ km}$ at $40\\text{ km/h}$ and returns at $60\\text{ km/h}$. What is its average speed?',
     'A', '$v_{\\text{avg}} = \\frac{2 \\times 40 \\times 60}{40 + 60} = 48\\text{ km/h}$.');

-- 2. Question Options (A-D)
INSERT INTO question_options (question_id, option_key, option_text)
SELECT id, 'A', '$2.5\\text{ m/s}^2$' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'B', '$5.0\\text{ m/s}^2$' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'C', '$5\\sqrt{3}\\text{ m/s}^2$' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'D', '$10.0\\text{ m/s}^2$' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'A', '$10\\,\\Omega$' FROM questions WHERE code = 'PHY-12-CE-028'
UNION ALL SELECT id, 'B', '$12\\,\\Omega$' FROM questions WHERE code = 'PHY-12-CE-028'
UNION ALL SELECT id, 'C', '$16\\,\\Omega$' FROM questions WHERE code = 'PHY-12-CE-028'
UNION ALL SELECT id, 'D', '$6\\,\\Omega$' FROM questions WHERE code = 'PHY-12-CE-028'
UNION ALL SELECT id, 'A', '$R = 40\\text{ m},\\; H_{\\max} = 10\\text{ m}$' FROM questions WHERE code = 'PHY-11-KIN-009'
UNION ALL SELECT id, 'B', '$R = 20\\text{ m},\\; H_{\\max} = 10\\text{ m}$' FROM questions WHERE code = 'PHY-11-KIN-009'
UNION ALL SELECT id, 'C', '$R = 40\\text{ m},\\; H_{\\max} = 20\\text{ m}$' FROM questions WHERE code = 'PHY-11-KIN-009'
UNION ALL SELECT id, 'D', '$R = 30\\text{ m},\\; H_{\\max} = 15\\text{ m}$' FROM questions WHERE code = 'PHY-11-KIN-009'
UNION ALL SELECT id, 'A', '$K_p = K_c(RT)^{2}$' FROM questions WHERE code = 'CHE-11-EQM-011'
UNION ALL SELECT id, 'B', '$K_p = K_c(RT)^{-2}$' FROM questions WHERE code = 'CHE-11-EQM-011'
UNION ALL SELECT id, 'C', '$K_p = K_c(RT)^{-1}$' FROM questions WHERE code = 'CHE-11-EQM-011'
UNION ALL SELECT id, 'D', '$K_p = K_c$' FROM questions WHERE code = 'CHE-11-EQM-011'
UNION ALL SELECT id, 'A', '$1.07\\text{ V}$' FROM questions WHERE code = 'CHE-12-ELC-034'
UNION ALL SELECT id, 'B', '$1.10\\text{ V}$' FROM questions WHERE code = 'CHE-12-ELC-034'
UNION ALL SELECT id, 'C', '$1.13\\text{ V}$' FROM questions WHERE code = 'CHE-12-ELC-034'
UNION ALL SELECT id, 'D', '$1.16\\text{ V}$' FROM questions WHERE code = 'CHE-12-ELC-034'
UNION ALL SELECT id, 'A', '$16$ chromosomes, $4C$ DNA' FROM questions WHERE code = 'BIO-11-CC-019'
UNION ALL SELECT id, 'B', '$32$ chromosomes, $4C$ DNA' FROM questions WHERE code = 'BIO-11-CC-019'
UNION ALL SELECT id, 'C', '$16$ chromosomes, $2C$ DNA' FROM questions WHERE code = 'BIO-11-CC-019'
UNION ALL SELECT id, 'D', '$32$ chromosomes, $2C$ DNA' FROM questions WHERE code = 'BIO-11-CC-019'
UNION ALL SELECT id, 'A', '$\\frac{\\pi}{2}$' FROM questions WHERE code = 'MAT-12-CAL-021'
UNION ALL SELECT id, 'B', '$\\frac{\\pi}{4}$' FROM questions WHERE code = 'MAT-12-CAL-021'
UNION ALL SELECT id, 'C', '$\\frac{\\pi}{8}$' FROM questions WHERE code = 'MAT-12-CAL-021'
UNION ALL SELECT id, 'D', '$1$' FROM questions WHERE code = 'MAT-12-CAL-021'
UNION ALL SELECT id, 'A', '$48\\text{ km/h}$' FROM questions WHERE code = 'APT-CUET-QA-003'
UNION ALL SELECT id, 'B', '$50\\text{ km/h}$' FROM questions WHERE code = 'APT-CUET-QA-003'
UNION ALL SELECT id, 'C', '$52\\text{ km/h}$' FROM questions WHERE code = 'APT-CUET-QA-003'
UNION ALL SELECT id, 'D', '$45\\text{ km/h}$' FROM questions WHERE code = 'APT-CUET-QA-003';

-- 3. Question Mappings
INSERT INTO question_mappings (question_id, board_name, class_level, exam_code)
SELECT id, 'CBSE', 'Class 11', 'NEET' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'Maharashtra Board', 'Class 11', 'MHT_CET' FROM questions WHERE code = 'PHY-11-NLM-014'
UNION ALL SELECT id, 'Maharashtra Board', 'Class 12', 'MHT_CET' FROM questions WHERE code = 'PHY-12-CE-028'
UNION ALL SELECT id, 'CBSE', 'Class 11', 'JEE_MAIN' FROM questions WHERE code = 'PHY-11-KIN-009'
UNION ALL SELECT id, 'CBSE', 'Class 11', 'NEET' FROM questions WHERE code = 'CHE-11-EQM-011'
UNION ALL SELECT id, 'CBSE', 'Class 12', 'JEE_MAIN' FROM questions WHERE code = 'CHE-12-ELC-034'
UNION ALL SELECT id, 'CBSE', 'Class 11', 'NEET' FROM questions WHERE code = 'BIO-11-CC-019'
UNION ALL SELECT id, 'CBSE', 'Class 12', 'JEE_MAIN' FROM questions WHERE code = 'MAT-12-CAL-021'
UNION ALL SELECT id, 'All India', 'UG Entrance', 'CUET_UG' FROM questions WHERE code = 'APT-CUET-QA-003';

-- 4. Tests
INSERT INTO tests (title, subtitle, exam_code, category, duration_minutes, correct_marks, incorrect_marks, access_scope, price_inr, attempt_limit)
VALUES
    ('NEET UG Grand Mock Test #04', 'Physics + Chemistry + Biology • Official NTA Pattern', 'NEET', 'Full Mock', 30, 4.00, -1.00, 'SHARED_PLATFORM', 149.00, 3),
    ('JEE Main 2026 Shift Simulator — PCM', 'Mechanics, Electrochemistry & Definite Integration', 'JEE_MAIN', 'Full Mock', 25, 4.00, -1.00, 'EXTERNAL_PAID', 199.00, 3),
    ('MHT-CET 2026 Diagnostic Demo Test', 'Free Public Demo • No Negative Marking', 'MHT_CET', 'Chapter Test', 15, 1.00, 0.00, 'FREE_DEMO', NULL, 5);

-- 5. Test Questions
INSERT INTO test_questions (test_id, question_id, sort_order)
SELECT t.id, q.id, 1 FROM tests t, questions q WHERE t.title = 'NEET UG Grand Mock Test #04' AND q.code = 'PHY-11-NLM-014'
UNION ALL SELECT t.id, q.id, 2 FROM tests t, questions q WHERE t.title = 'NEET UG Grand Mock Test #04' AND q.code = 'PHY-12-CE-028'
UNION ALL SELECT t.id, q.id, 3 FROM tests t, questions q WHERE t.title = 'NEET UG Grand Mock Test #04' AND q.code = 'CHE-11-EQM-011'
UNION ALL SELECT t.id, q.id, 4 FROM tests t, questions q WHERE t.title = 'NEET UG Grand Mock Test #04' AND q.code = 'BIO-11-CC-019'
UNION ALL SELECT t.id, q.id, 1 FROM tests t, questions q WHERE t.title = 'JEE Main 2026 Shift Simulator — PCM' AND q.code = 'PHY-11-KIN-009'
UNION ALL SELECT t.id, q.id, 2 FROM tests t, questions q WHERE t.title = 'JEE Main 2026 Shift Simulator — PCM' AND q.code = 'CHE-12-ELC-034'
UNION ALL SELECT t.id, q.id, 3 FROM tests t, questions q WHERE t.title = 'JEE Main 2026 Shift Simulator — PCM' AND q.code = 'MAT-12-CAL-021'
UNION ALL SELECT t.id, q.id, 1 FROM tests t, questions q WHERE t.title = 'MHT-CET 2026 Diagnostic Demo Test' AND q.code = 'PHY-11-NLM-014'
UNION ALL SELECT t.id, q.id, 2 FROM tests t, questions q WHERE t.title = 'MHT-CET 2026 Diagnostic Demo Test' AND q.code = 'PHY-12-CE-028'
UNION ALL SELECT t.id, q.id, 3 FROM tests t, questions q WHERE t.title = 'MHT-CET 2026 Diagnostic Demo Test' AND q.code = 'MAT-12-CAL-021';

-- 6. Institutes & Batches
INSERT INTO institutes (name, city, status, pricing_model, seat_limit)
VALUES
    ('Sankalp Science Academy', 'Pune, MH', 'ACTIVE', 'PER_STUDENT', 500),
    ('VidyaBharti Jr. College & Coaching', 'Nagpur, MH', 'ACTIVE', 'BATCH_PACKAGE', 250),
    ('Apex Olympiad & NEET Hub', 'Kolhapur, MH', 'PENDING_VERIFICATION', 'YEARLY_SUBSCRIPTION', 300);

INSERT INTO batches (institute_id, name, target_exam_code, academic_year, seat_cap)
SELECT id, 'NEET Repeaters Gold 2027', 'NEET', '2026-27', 160 FROM institutes WHERE name = 'Sankalp Science Academy'
UNION ALL SELECT id, 'JEE Main Rankers Class 12', 'JEE_MAIN', '2026-27', 150 FROM institutes WHERE name = 'Sankalp Science Academy'
UNION ALL SELECT id, 'MHT-CET PCM/PCB Target Batch', 'MHT_CET', '2026-27', 190 FROM institutes WHERE name = 'Sankalp Science Academy';

INSERT INTO institute_invoices (invoice_number, institute_id, billing_period, eligible_students, amount_inr, status)
SELECT 'INV-INST-2026-114', id, 'Nov 2026 (Snapshot: 412 active students)', 412, 123600.00, 'PAID' FROM institutes WHERE name = 'Sankalp Science Academy'
UNION ALL SELECT 'INV-INST-2026-102', id, 'Q4 2026 Batch Package (250 seats)', 218, 85000.00, 'PENDING' FROM institutes WHERE name = 'VidyaBharti Jr. College & Coaching';

INSERT INTO audit_logs (actor_role, action_type, scope, detail)
VALUES
    ('PLATFORM_ADMIN', 'SYSTEM_SEED_INITIALIZED', 'Security', 'Seeded initial centralized MCQ bank, exam tracks, and institute records.');
