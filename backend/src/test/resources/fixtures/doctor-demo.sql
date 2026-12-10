-- DR-07: fictional doctor, one online session in progress, and three appointments.
-- Every name, identifier and hash here is made up. Load only into a disposable
-- development or test database. The backend never loads this file automatically.
INSERT INTO specialisations (name, description)
VALUES ('DEMO General Medicine', 'Synthetic demo specialisation');

INSERT INTO rooms (room_number, location)
VALUES ('DEMO-R1', 'Synthetic demo room');

INSERT INTO users (email_ciphertext, email_hmac, password_hash, role)
VALUES ('demo-doctor-ciphertext', 'demo-doctor-hmac', 'demo-no-login', 'DOCTOR');

INSERT INTO doctors (user_id, specialisation_id, display_name, slmc_number)
SELECT u.id, s.id, 'DEMO Doctor', 'DEMO-SLMC-0001'
FROM users u, specialisations s
WHERE u.email_hmac = 'demo-doctor-hmac' AND s.name = 'DEMO General Medicine';

INSERT INTO sessions (doctor_id, room_id, session_date, start_time, end_time,
    session_type, max_patients, minutes_per_patient, status,
    next_appointment_number, current_appointment_number)
SELECT d.id, r.id, DATE '2032-09-01', TIME '09:00', TIME '11:00',
    'online', 10, 10, 'in_progress', 4, 0
FROM doctors d, rooms r
WHERE d.slmc_number = 'DEMO-SLMC-0001' AND r.room_number = 'DEMO-R1';

INSERT INTO users (email_ciphertext, email_hmac, password_hash, role)
VALUES ('demo-patient-1-ciphertext', 'demo-patient-1-hmac', 'demo-no-login', 'CUSTOMER'),
       ('demo-patient-2-ciphertext', 'demo-patient-2-hmac', 'demo-no-login', 'CUSTOMER'),
       ('demo-patient-3-ciphertext', 'demo-patient-3-hmac', 'demo-no-login', 'CUSTOMER');

INSERT INTO patients (user_id, full_name_ciphertext)
SELECT u.id, 'demo-name-ciphertext-1' FROM users u WHERE u.email_hmac = 'demo-patient-1-hmac';
INSERT INTO patients (user_id, full_name_ciphertext)
SELECT u.id, 'demo-name-ciphertext-2' FROM users u WHERE u.email_hmac = 'demo-patient-2-hmac';
INSERT INTO patients (user_id, full_name_ciphertext)
SELECT u.id, 'demo-name-ciphertext-3' FROM users u WHERE u.email_hmac = 'demo-patient-3-hmac';

INSERT INTO appointments (patient_id, session_id, appointment_number, booking_reference, status)
SELECT p.id, s.id, 1, 'BK-DEMO-0001', 'booked'
FROM patients p JOIN users u ON u.id = p.user_id, sessions s JOIN doctors d ON d.id = s.doctor_id
WHERE u.email_hmac = 'demo-patient-1-hmac' AND d.slmc_number = 'DEMO-SLMC-0001';

INSERT INTO appointments (patient_id, session_id, appointment_number, booking_reference, status)
SELECT p.id, s.id, 2, 'BK-DEMO-0002', 'arrived'
FROM patients p JOIN users u ON u.id = p.user_id, sessions s JOIN doctors d ON d.id = s.doctor_id
WHERE u.email_hmac = 'demo-patient-2-hmac' AND d.slmc_number = 'DEMO-SLMC-0001';

INSERT INTO appointments (patient_id, session_id, appointment_number, booking_reference, status)
SELECT p.id, s.id, 3, 'BK-DEMO-0003', 'booked'
FROM patients p JOIN users u ON u.id = p.user_id, sessions s JOIN doctors d ON d.id = s.doctor_id
WHERE u.email_hmac = 'demo-patient-3-hmac' AND d.slmc_number = 'DEMO-SLMC-0001';
