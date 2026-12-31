-- 1. Workout Types
INSERT INTO workout_types (name, description)
VALUES
    ('Yoga', 'Relaxing stretching and breathing session'),
    ('Pilates', 'Core strength and flexibility workout'),
    ('HIIT', 'High-intensity interval training')
    ON CONFLICT (name) DO NOTHING;

-- 2. Trainers
INSERT INTO trainers (first_name, last_name, email, bio)
VALUES
    ('Elena', 'Petrova', 'elena.petrova@fitness.bg', 'Certified Pilates and Yoga instructor'),
    ('Georgi', 'Ivanov', 'georgi.ivanov@fitness.bg', 'Strength and HIIT coach with 6 years of experience'),
    ('Maria', 'Dimitrova', 'maria.dimitrova@fitness.bg', 'Yoga specialist focused on mobility and posture')
    ON CONFLICT (email) DO NOTHING;

-- 3. Trainer - WorkoutType relationships
INSERT INTO trainer_workout_types (trainer_id, workout_type_id)
SELECT t.id, wt.id
FROM trainers t, workout_types wt
WHERE (t.email = 'elena.petrova@fitness.bg' AND wt.name IN ('Pilates', 'Yoga'))
   OR (t.email = 'georgi.ivanov@fitness.bg' AND wt.name = 'HIIT')
   OR (t.email = 'maria.dimitrova@fitness.bg' AND wt.name = 'Yoga')
    ON CONFLICT DO NOTHING;

-- 4. Members
INSERT INTO members (first_name, last_name, email, phone, total_penalty_fees)
VALUES
    ('Ivan', 'Georgiev', 'ivan.georgiev@example.com', '+359888111222', 0.00),
    ('Petya', 'Stoyanova', 'petya.stoyanova@example.com', '+359888333444', 0.00),
    ('Nikolay', 'Todorov', 'nikolay.todorov@example.com', '+359888555666', 0.00)
    ON CONFLICT (email) DO NOTHING;

-- 5. Workout Sessions (always scheduled in the future)
INSERT INTO workout_sessions (title, start_time, end_time, max_capacity, booked_count, version, trainer_id, workout_type_id)
SELECT
    'Morning Pilates',
    CURRENT_DATE + INTERVAL '2 days 10 hours',
    CURRENT_DATE + INTERVAL '2 days 11 hours',
    2,
    0,
    0,
    t.id,
    wt.id
FROM trainers t, workout_types wt
WHERE t.email = 'elena.petrova@fitness.bg'
  AND wt.name = 'Pilates'
  AND NOT EXISTS (SELECT 1 FROM workout_sessions WHERE title = 'Morning Pilates');

INSERT INTO workout_sessions (title, start_time, end_time, max_capacity, booked_count, version, trainer_id, workout_type_id)
SELECT
    'Power HIIT',
    CURRENT_DATE + INTERVAL '2 days 18 hours',
    CURRENT_DATE + INTERVAL '2 days 19 hours',
    10,
    0,
    0,
    t.id,
    wt.id
FROM trainers t, workout_types wt
WHERE t.email = 'georgi.ivanov@fitness.bg'
  AND wt.name = 'HIIT'
  AND NOT EXISTS (SELECT 1 FROM workout_sessions WHERE title = 'Power HIIT');

INSERT INTO workout_sessions (title, start_time, end_time, max_capacity, booked_count, version, trainer_id, workout_type_id)
SELECT
    'Evening Yoga',
    CURRENT_DATE + INTERVAL '3 days 17 hours',
    CURRENT_DATE + INTERVAL '3 days 18 hours',
    12,
    0,
    0,
    t.id,
    wt.id
FROM trainers t, workout_types wt
WHERE t.email = 'maria.dimitrova@fitness.bg'
  AND wt.name = 'Yoga'
  AND NOT EXISTS (SELECT 1 FROM workout_sessions WHERE title = 'Evening Yoga');
