-- Seed default subjects & extensible exam tracks
INSERT INTO subjects (name) VALUES
    ('Physics'),
    ('Chemistry'),
    ('Biology'),
    ('Mathematics'),
    ('Quantitative Aptitude'),
    ('Logical Reasoning'),
    ('General Studies');

INSERT INTO exam_definitions (code, name, category, description, default_correct_marks, default_incorrect_marks, default_duration_minutes, subjects_csv)
VALUES
    ('NEET', 'NEET UG', 'Medical', 'National Eligibility cum Entrance Test (Medical)', 4.00, -1.00, 180, 'Physics,Chemistry,Biology'),
    ('JEE_MAIN', 'JEE Main', 'Engineering', 'Joint Entrance Examination (Engineering)', 4.00, -1.00, 180, 'Physics,Chemistry,Mathematics'),
    ('MHT_CET', 'MHT-CET', 'State CET', 'Maharashtra Common Entrance Test (PCM & PCB)', 1.00, 0.00, 90, 'Physics,Chemistry,Mathematics,Biology'),
    ('BOARD_12', 'Class 12 Boards', 'School Board', 'CBSE, ICSE & State Board Class 11-12', 1.00, 0.00, 60, 'Physics,Chemistry,Biology,Mathematics'),
    ('CUET_UG', 'CUET UG', 'University / Custom', 'Central University Entrance Test - Domain + General Test', 5.00, -1.00, 45, 'Quantitative Aptitude,Logical Reasoning,General Studies,Physics,Mathematics');
