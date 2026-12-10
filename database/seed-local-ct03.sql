-- LOCAL DEVELOPMENT ONLY: Fictional synthetic seed data for verifying CT-03 doctor/session discovery.
-- Never run against production. Contains zero real personal data or real credentials.
-- Idempotent on unique keys (specialisations.name, rooms.room_number, users.email_hmac, doctors.slmc_number).

BEGIN;

INSERT INTO public.specialisations (name, description, active)
VALUES
    ('Cardiology', 'Heart and cardiovascular care', TRUE),
    ('Dermatology', 'Skin, hair, and nail conditions', TRUE),
    ('General Medicine', 'Primary internal medicine consultations', TRUE),
    ('Pediatrics', 'Child and adolescent healthcare', TRUE)
ON CONFLICT (name) DO NOTHING;

INSERT INTO public.rooms (room_number, location, active)
VALUES
    ('C-101', 'Ground Floor, East Wing', TRUE),
    ('C-204', '2nd Floor, Cardiac Centre', TRUE),
    ('P-105', '1st Floor, Pediatric Wing', TRUE)
ON CONFLICT (room_number) DO NOTHING;

-- Synthetic placeholder DOCTOR user accounts (non-loginable synthetic password hashes & ciphertexts).
INSERT INTO public.users (email_ciphertext, email_hmac, password_hash, role, active, locked, failed_login_attempts)
VALUES
    ('v1:synthetic:cardio-doctor', '0000000000000000000000000000000000000000000000000000000000000101', '$2a$10$syntheticplaceholderhashforseedonly000000000000000000001', 'DOCTOR', TRUE, FALSE, 0),
    ('v1:synthetic:derm-doctor',   '0000000000000000000000000000000000000000000000000000000000000102', '$2a$10$syntheticplaceholderhashforseedonly000000000000000000002', 'DOCTOR', TRUE, FALSE, 0),
    ('v1:synthetic:gen-doctor',    '0000000000000000000000000000000000000000000000000000000000000103', '$2a$10$syntheticplaceholderhashforseedonly000000000000000000003', 'DOCTOR', TRUE, FALSE, 0),
    ('v1:synthetic:ped-doctor',    '0000000000000000000000000000000000000000000000000000000000000104', '$2a$10$syntheticplaceholderhashforseedonly000000000000000000004', 'DOCTOR', TRUE, FALSE, 0),
    ('v1:synthetic:inactive-doc',  '0000000000000000000000000000000000000000000000000000000000000105', '$2a$10$syntheticplaceholderhashforseedonly000000000000000000005', 'DOCTOR', FALSE, FALSE, 0)
ON CONFLICT (email_hmac) DO NOTHING;

INSERT INTO public.doctors (user_id, specialisation_id, display_name, slmc_number, qualifications, consultation_fee, bio, active)
SELECT u.id, s.id, d.display_name, d.slmc_number, d.qualifications, d.consultation_fee, d.bio, d.active
FROM (
    VALUES
        ('0000000000000000000000000000000000000000000000000000000000000101', 'Cardiology', 'Dr. Nimal Perera', 'SLMC-SYN-1001', 'MBBS, MD (Cardiology)', 4500.00, 'Fictional consultant cardiologist specializing in preventive heart care.', TRUE),
        ('0000000000000000000000000000000000000000000000000000000000000102', 'Dermatology', 'Dr. Kavindi Silva', 'SLMC-SYN-1002', 'MBBS, MD (Dermatology)', 3800.00, 'Fictional consultant dermatologist offering in-clinic and online reviews.', TRUE),
        ('0000000000000000000000000000000000000000000000000000000000000103', 'General Medicine', 'Dr. Ruwan Fernando', 'SLMC-SYN-1003', 'MBBS, MRCP (UK)', 2800.00, 'Fictional specialist physician for general adult consultations.', TRUE),
        ('0000000000000000000000000000000000000000000000000000000000000104', 'Pediatrics', 'Dr. Dilani Jayawardena', 'SLMC-SYN-1004', 'MBBS, DCH, MD (Paediatrics)', 3500.00, 'Fictional consultant pediatrician providing child wellness and acute care.', TRUE),
        ('0000000000000000000000000000000000000000000000000000000000000105', 'Cardiology', 'Dr. Inactive Sample', 'SLMC-SYN-1099', 'MBBS', 3000.00, 'Inactive fictional doctor that must not appear in public search.', FALSE)
) AS d(email_hmac, spec_name, display_name, slmc_number, qualifications, consultation_fee, bio, active)
JOIN public.users u ON u.email_hmac = d.email_hmac
JOIN public.specialisations s ON s.name = d.spec_name
ON CONFLICT (slmc_number) DO NOTHING;

-- Insert fictional upcoming sessions only if none exist for these doctors yet.
INSERT INTO public.sessions (
    doctor_id, room_id, session_date, start_time, end_time, session_type,
    max_patients, minutes_per_patient, fee, delay_minutes,
    next_appointment_number, current_appointment_number, status
)
SELECT
    doc.id,
    rm.id,
    (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Colombo')::date + s.day_offset,
    s.start_time::time,
    s.end_time::time,
    s.session_type,
    s.max_patients,
    s.minutes_per_patient,
    s.fee,
    0,
    s.next_appt_num,
    0,
    s.status
FROM (
    VALUES
        ('SLMC-SYN-1001', 'C-204', 1, '09:00', '12:00', 'PHYSICAL', 18, 10, 4500.00, 4, 'OPEN'),
        ('SLMC-SYN-1001', NULL,    2, '18:00', '20:00', 'ONLINE',   12, 10, 4000.00, 1, 'SCHEDULED'),
        ('SLMC-SYN-1002', 'C-101', 1, '14:00', '17:00', 'PHYSICAL', 15, 12, 3800.00, 6, 'OPEN'),
        ('SLMC-SYN-1002', NULL,    3, '19:00', '21:00', 'ONLINE',   10, 12, 3400.00, 2, 'OPEN'),
        ('SLMC-SYN-1003', 'C-101', 2, '08:30', '11:30', 'PHYSICAL', 20, 10, 2800.00, 1, 'OPEN'),
        ('SLMC-SYN-1003', NULL,    1, '17:30', '19:30', 'ONLINE',   12, 10, 2500.00, 3, 'OPEN'),
        ('SLMC-SYN-1004', 'P-105', 2, '15:00', '18:00', 'PHYSICAL', 15, 12, 3500.00, 5, 'SCHEDULED'),
        ('SLMC-SYN-1001', 'C-204', 4, '09:00', '11:00', 'PHYSICAL', 12, 10, 4500.00, 1, 'CANCELLED')
) AS s(slmc_number, room_number, day_offset, start_time, end_time, session_type, max_patients, minutes_per_patient, fee, next_appt_num, status)
JOIN public.doctors doc ON doc.slmc_number = s.slmc_number
LEFT JOIN public.rooms rm ON rm.room_number = s.room_number
WHERE NOT EXISTS (
    SELECT 1
    FROM public.sessions existing
    WHERE existing.doctor_id = doc.id
      AND existing.session_date = (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Colombo')::date + s.day_offset
      AND existing.start_time = s.start_time::time
);

COMMIT;
