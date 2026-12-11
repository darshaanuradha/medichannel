-- MediChannel Local Development Sample Data Seed Script (PostgreSQL / medichannel_dev)
-- LOCAL DEVELOPMENT ONLY: Do NOT run against staging or production databases.
-- Requires Flyway migrations V1-V10 to be applied first.
--
-- Notes on local dev encryption (run-local.ps1 / %LOCALAPPDATA%\MediChannel\dev-secrets):
-- 1. Staff/customer login emails and passwords depend on your machine-local email-hmac and
--    email-encryption keys. Register real login accounts via /register or /admin/users first;
--    this script will automatically reuse existing real encrypted CUSTOMER patients (v1:...)
--    and any existing MANAGER/ADMIN users when populating appointments, feedback, and alerts.
-- 2. Synthetic fallback user rows created here use synthetic placeholder hashes/HMACs for
--    relational reporting/dashboard seeding and are not meant for password login.

BEGIN;

DO $$
DECLARE
    v_today_colombo DATE := (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Colombo')::date;

    -- Actor IDs
    v_manager_user_id BIGINT;
    v_doc_user_1 BIGINT;
    v_doc_user_2 BIGINT;
    v_doc_user_3 BIGINT;
    v_doc_user_eligible BIGINT;
    v_cust_user_1 BIGINT;
    v_cust_user_2 BIGINT;
    v_cust_user_3 BIGINT;
    v_cust_user_4 BIGINT;

    -- Master data IDs
    v_spec_cardio BIGINT;
    v_spec_derm BIGINT;
    v_spec_gp BIGINT;
    v_room_101 BIGINT;
    v_room_102 BIGINT;
    v_room_201 BIGINT;

    -- Doctor IDs
    v_doc_1 BIGINT;
    v_doc_2 BIGINT;
    v_doc_3 BIGINT;

    -- Patient IDs
    v_pat_1 BIGINT;
    v_pat_2 BIGINT;
    v_pat_3 BIGINT;
    v_pat_4 BIGINT;
    v_real_patient RECORD;

    -- Session IDs
    v_sess_d2_cardio BIGINT;
    v_sess_d1_derm BIGINT;
    v_sess_today_gp_done BIGINT;
    v_sess_today_cardio_live BIGINT;
    v_sess_today_online BIGINT;
    v_sess_p1_derm BIGINT;
    v_sess_p2_gp BIGINT;

    -- Appointment IDs (for payments / feedback)
    v_appt_d2_1 BIGINT;
    v_appt_d2_2 BIGINT;
    v_appt_d2_3 BIGINT;
    v_appt_d1_1 BIGINT;
    v_appt_d1_2 BIGINT;
    v_appt_today_gp_1 BIGINT;
    v_appt_today_gp_2 BIGINT;
    v_appt_today_live_1 BIGINT;
    v_appt_today_live_2 BIGINT;
    v_appt_today_live_3 BIGINT;
    v_appt_today_live_4 BIGINT;
    v_appt_today_online_1 BIGINT;
    v_appt_today_online_2 BIGINT;
    v_appt_today_online_3 BIGINT;

    v_placeholder_bcrypt CONSTANT TEXT := '$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW';
BEGIN
    -- ------------------------------------------------------------------------
    -- 1. Seed / Resolve Manager User
    -- ------------------------------------------------------------------------
    SELECT id INTO v_manager_user_id
    FROM public.users
    WHERE role = 'MANAGER' AND account_status = 'ACTIVE'
    ORDER BY id
    LIMIT 1;

    IF v_manager_user_id IS NULL THEN
        INSERT INTO public.users (
            email_ciphertext, email_hmac, password_hash, role, active, account_status,
            locked, failed_login_attempts, display_name_ciphertext
        )
        VALUES (
            'dev-seed:manager@medichannel.local', 'seed-hmac-manager-01', v_placeholder_bcrypt,
            'MANAGER', TRUE, 'ACTIVE', FALSE, 0, NULL
        )
        ON CONFLICT (email_hmac) DO NOTHING;

        SELECT id INTO v_manager_user_id
        FROM public.users
        WHERE email_hmac = 'seed-hmac-manager-01';
    END IF;

    -- ------------------------------------------------------------------------
    -- 2. Seed Specialisations & Consultation Rooms (MN-01)
    -- ------------------------------------------------------------------------
    INSERT INTO public.specialisations (name, description, active)
    VALUES
        ('Cardiology', 'Heart, hypertension, and cardiovascular outpatient clinics.', TRUE),
        ('Dermatology', 'Clinical dermatology, skin allergy, and minor procedures.', TRUE),
        ('General Practice', 'Primary family consultations and chronic follow-ups.', TRUE)
    ON CONFLICT (name) DO NOTHING;

    SELECT id INTO v_spec_cardio FROM public.specialisations WHERE name = 'Cardiology';
    SELECT id INTO v_spec_derm FROM public.specialisations WHERE name = 'Dermatology';
    SELECT id INTO v_spec_gp FROM public.specialisations WHERE name = 'General Practice';

    INSERT INTO public.rooms (room_number, location, active)
    VALUES
        ('Room 101', 'Ground Floor - East Wing', TRUE),
        ('Room 102', 'Ground Floor - West Wing', TRUE),
        ('Room 201', 'Second Floor - Specialist Suite', TRUE)
    ON CONFLICT (room_number) DO NOTHING;

    SELECT id INTO v_room_101 FROM public.rooms WHERE room_number = 'Room 101';
    SELECT id INTO v_room_102 FROM public.rooms WHERE room_number = 'Room 102';
    SELECT id INTO v_room_201 FROM public.rooms WHERE room_number = 'Room 201';

    -- ------------------------------------------------------------------------
    -- 3. Seed Doctor Accounts & Doctor Profiles (MN-01)
    -- ------------------------------------------------------------------------
    INSERT INTO public.users (
        email_ciphertext, email_hmac, password_hash, role, active, account_status,
        locked, failed_login_attempts, display_name_ciphertext
    )
    VALUES
        ('dev-seed:dr.perera@medichannel.local', 'seed-hmac-doctor-01', v_placeholder_bcrypt, 'DOCTOR', TRUE, 'ACTIVE', FALSE, 0, NULL),
        ('dev-seed:dr.fernando@medichannel.local', 'seed-hmac-doctor-02', v_placeholder_bcrypt, 'DOCTOR', TRUE, 'ACTIVE', FALSE, 0, NULL),
        ('dev-seed:dr.jayawardena@medichannel.local', 'seed-hmac-doctor-03', v_placeholder_bcrypt, 'DOCTOR', TRUE, 'ACTIVE', FALSE, 0, NULL),
        ('dev-seed:dr.eligible@medichannel.local', 'seed-hmac-doctor-eligible-01', v_placeholder_bcrypt, 'DOCTOR', TRUE, 'ACTIVE', FALSE, 0, NULL)
    ON CONFLICT (email_hmac) DO NOTHING;

    SELECT id INTO v_doc_user_1 FROM public.users WHERE email_hmac = 'seed-hmac-doctor-01';
    SELECT id INTO v_doc_user_2 FROM public.users WHERE email_hmac = 'seed-hmac-doctor-02';
    SELECT id INTO v_doc_user_3 FROM public.users WHERE email_hmac = 'seed-hmac-doctor-03';
    SELECT id INTO v_doc_user_eligible FROM public.users WHERE email_hmac = 'seed-hmac-doctor-eligible-01';

    INSERT INTO public.doctors (
        user_id, specialisation_id, display_name, slmc_number, qualifications,
        consultation_fee, bio, active
    )
    VALUES
        (v_doc_user_1, v_spec_cardio, 'Dr. Kavinda Perera', 'SLMC-24101', 'MBBS, MD, MRCP (Cardiology)', 3500.00, 'Senior consultant cardiologist.', TRUE),
        (v_doc_user_2, v_spec_derm, 'Dr. Nimali Fernando', 'SLMC-25892', 'MBBS, MD (Dermatology)', 3000.00, 'Consultant dermatologist specializing in clinical skin care.', TRUE),
        (v_doc_user_3, v_spec_gp, 'Dr. Ruwan Jayawardena', 'SLMC-21904', 'MBBS, DFM', 2500.00, 'Family physician with 12 years of outpatient care experience.', TRUE)
    ON CONFLICT DO NOTHING;

    SELECT id INTO v_doc_1 FROM public.doctors WHERE user_id = v_doc_user_1 OR slmc_number = 'SLMC-24101' LIMIT 1;
    SELECT id INTO v_doc_2 FROM public.doctors WHERE user_id = v_doc_user_2 OR slmc_number = 'SLMC-25892' LIMIT 1;
    SELECT id INTO v_doc_3 FROM public.doctors WHERE user_id = v_doc_user_3 OR slmc_number = 'SLMC-21904' LIMIT 1;

    -- ------------------------------------------------------------------------
    -- 4. Resolve Real Encrypted Patients First, Otherwise Seed Dev Patients
    -- ------------------------------------------------------------------------
    FOR v_real_patient IN
        SELECT p.id, p.user_id
        FROM public.patients p
        WHERE p.full_name_ciphertext LIKE 'v1:%'
        ORDER BY p.id
        LIMIT 4
    LOOP
        IF v_pat_1 IS NULL THEN
            v_pat_1 := v_real_patient.id;
            v_cust_user_1 := v_real_patient.user_id;
        ELSIF v_pat_2 IS NULL THEN
            v_pat_2 := v_real_patient.id;
            v_cust_user_2 := v_real_patient.user_id;
        ELSIF v_pat_3 IS NULL THEN
            v_pat_3 := v_real_patient.id;
            v_cust_user_3 := v_real_patient.user_id;
        ELSIF v_pat_4 IS NULL THEN
            v_pat_4 := v_real_patient.id;
            v_cust_user_4 := v_real_patient.user_id;
        END IF;
    END LOOP;

    INSERT INTO public.users (
        email_ciphertext, email_hmac, password_hash, role, active, account_status,
        locked, failed_login_attempts
    )
    VALUES
        ('dev-seed:patient1@medichannel.local', 'seed-hmac-customer-01', v_placeholder_bcrypt, 'CUSTOMER', TRUE, 'ACTIVE', FALSE, 0),
        ('dev-seed:patient2@medichannel.local', 'seed-hmac-customer-02', v_placeholder_bcrypt, 'CUSTOMER', TRUE, 'ACTIVE', FALSE, 0),
        ('dev-seed:patient3@medichannel.local', 'seed-hmac-customer-03', v_placeholder_bcrypt, 'CUSTOMER', TRUE, 'ACTIVE', FALSE, 0),
        ('dev-seed:patient4@medichannel.local', 'seed-hmac-customer-04', v_placeholder_bcrypt, 'CUSTOMER', TRUE, 'ACTIVE', FALSE, 0)
    ON CONFLICT (email_hmac) DO NOTHING;

    IF v_pat_1 IS NULL THEN
        SELECT id INTO v_cust_user_1 FROM public.users WHERE email_hmac = 'seed-hmac-customer-01';
        INSERT INTO public.patients (user_id, full_name_ciphertext, nic_hmac, phone_ciphertext)
        VALUES (v_cust_user_1, 'dev-seed:Amaya Wijesinghe', 'seed-nic-hmac-01', NULL)
        ON CONFLICT (user_id) DO NOTHING;
        SELECT id INTO v_pat_1 FROM public.patients WHERE user_id = v_cust_user_1;
    END IF;

    IF v_pat_2 IS NULL THEN
        SELECT id INTO v_cust_user_2 FROM public.users WHERE email_hmac = 'seed-hmac-customer-02';
        INSERT INTO public.patients (user_id, full_name_ciphertext, nic_hmac, phone_ciphertext)
        VALUES (v_cust_user_2, 'dev-seed:Kasun Bandara', 'seed-nic-hmac-02', NULL)
        ON CONFLICT (user_id) DO NOTHING;
        SELECT id INTO v_pat_2 FROM public.patients WHERE user_id = v_cust_user_2;
    END IF;

    IF v_pat_3 IS NULL THEN
        SELECT id INTO v_cust_user_3 FROM public.users WHERE email_hmac = 'seed-hmac-customer-03';
        INSERT INTO public.patients (user_id, full_name_ciphertext, nic_hmac, phone_ciphertext)
        VALUES (v_cust_user_3, 'dev-seed:Dilani Senanayake', 'seed-nic-hmac-03', NULL)
        ON CONFLICT (user_id) DO NOTHING;
        SELECT id INTO v_pat_3 FROM public.patients WHERE user_id = v_cust_user_3;
    END IF;

    IF v_pat_4 IS NULL THEN
        SELECT id INTO v_cust_user_4 FROM public.users WHERE email_hmac = 'seed-hmac-customer-04';
        INSERT INTO public.patients (user_id, full_name_ciphertext, nic_hmac, phone_ciphertext)
        VALUES (v_cust_user_4, 'dev-seed:Tharindu Silva', 'seed-nic-hmac-04', NULL)
        ON CONFLICT (user_id) DO NOTHING;
        SELECT id INTO v_pat_4 FROM public.patients WHERE user_id = v_cust_user_4;
    END IF;

    -- ------------------------------------------------------------------------
    -- 5. Seed Clinic Sessions (Recent Completed, Today Live, Upcoming)
    -- ------------------------------------------------------------------------
    -- 5a. Two days ago: Cardiology PHYSICAL (COMPLETED)
    SELECT id INTO v_sess_d2_cardio FROM public.sessions
    WHERE doctor_id = v_doc_1 AND session_date = (v_today_colombo - 2) AND start_time = TIME '09:00:00'
    LIMIT 1;
    IF v_sess_d2_cardio IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_1, v_room_101, v_today_colombo - 2, TIME '09:00:00', TIME '11:30:00', 'PHYSICAL',
            15, 10, 3500.00, 0, 4, 3, 'COMPLETED'
        ) RETURNING id INTO v_sess_d2_cardio;
    END IF;

    -- 5b. Yesterday: Dermatology ONLINE (COMPLETED)
    SELECT id INTO v_sess_d1_derm FROM public.sessions
    WHERE doctor_id = v_doc_2 AND session_date = (v_today_colombo - 1) AND start_time = TIME '14:00:00'
    LIMIT 1;
    IF v_sess_d1_derm IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_2, NULL, v_today_colombo - 1, TIME '14:00:00', TIME '16:00:00', 'ONLINE',
            12, 10, 3000.00, 0, 3, 2, 'COMPLETED'
        ) RETURNING id INTO v_sess_d1_derm;
    END IF;

    -- 5c. Today morning: General Practice PHYSICAL (COMPLETED)
    SELECT id INTO v_sess_today_gp_done FROM public.sessions
    WHERE doctor_id = v_doc_3 AND session_date = v_today_colombo AND start_time = TIME '08:00:00'
    LIMIT 1;
    IF v_sess_today_gp_done IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_3, v_room_102, v_today_colombo, TIME '08:00:00', TIME '10:00:00', 'PHYSICAL',
            12, 10, 2500.00, 0, 3, 2, 'COMPLETED'
        ) RETURNING id INTO v_sess_today_gp_done;
    END IF;

    -- 5d. Today active queue: Cardiology PHYSICAL Room 101 (IN_PROGRESS)
    SELECT id INTO v_sess_today_cardio_live FROM public.sessions
    WHERE doctor_id = v_doc_1 AND session_date = v_today_colombo AND start_time = TIME '10:30:00'
    LIMIT 1;
    IF v_sess_today_cardio_live IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_1, v_room_101, v_today_colombo, TIME '10:30:00', TIME '13:30:00', 'PHYSICAL',
            18, 10, 3500.00, 10, 5, 2, 'IN_PROGRESS'
        ) RETURNING id INTO v_sess_today_cardio_live;
    END IF;

    -- 5e. Today evening: Dermatology ONLINE (SCHEDULED)
    SELECT id INTO v_sess_today_online FROM public.sessions
    WHERE doctor_id = v_doc_2 AND session_date = v_today_colombo AND start_time = TIME '17:00:00'
    LIMIT 1;
    IF v_sess_today_online IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_2, NULL, v_today_colombo, TIME '17:00:00', TIME '19:30:00', 'ONLINE',
            15, 10, 3000.00, 0, 4, 0, 'SCHEDULED'
        ) RETURNING id INTO v_sess_today_online;
    END IF;

    -- 5f. Upcoming +1 day: Dermatology PHYSICAL Room 201 (SCHEDULED)
    SELECT id INTO v_sess_p1_derm FROM public.sessions
    WHERE doctor_id = v_doc_2 AND session_date = (v_today_colombo + 1) AND start_time = TIME '09:30:00'
    LIMIT 1;
    IF v_sess_p1_derm IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_2, v_room_201, v_today_colombo + 1, TIME '09:30:00', TIME '12:00:00', 'PHYSICAL',
            15, 10, 3000.00, 0, 1, 0, 'SCHEDULED'
        ) RETURNING id INTO v_sess_p1_derm;
    END IF;

    -- 5g. Upcoming +2 days: General Practice PHYSICAL Room 102 (SCHEDULED)
    SELECT id INTO v_sess_p2_gp FROM public.sessions
    WHERE doctor_id = v_doc_3 AND session_date = (v_today_colombo + 2) AND start_time = TIME '15:00:00'
    LIMIT 1;
    IF v_sess_p2_gp IS NULL THEN
        INSERT INTO public.sessions (
            doctor_id, room_id, session_date, start_time, end_time, session_type,
            max_patients, minutes_per_patient, fee, delay_minutes,
            next_appointment_number, current_appointment_number, status
        ) VALUES (
            v_doc_3, v_room_102, v_today_colombo + 2, TIME '15:00:00', TIME '18:00:00', 'PHYSICAL',
            20, 10, 2500.00, 0, 1, 0, 'SCHEDULED'
        ) RETURNING id INTO v_sess_p2_gp;
    END IF;

    -- ------------------------------------------------------------------------
    -- 6. Seed Appointments & Payments (MN-03 & MN-04 Report Metrics)
    -- ------------------------------------------------------------------------
    -- Day -2 Cardiology
    INSERT INTO public.appointments (
        patient_id, session_id, appointment_number, booking_reference,
        reason_ciphertext, status, payment_status, booked_at
    ) VALUES
        (v_pat_1, v_sess_d2_cardio, 1, 'SEED-APPT-D2-01', NULL, 'COMPLETED', 'paid', ((v_today_colombo - 2)::timestamp + TIME '08:15:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_2, v_sess_d2_cardio, 2, 'SEED-APPT-D2-02', NULL, 'COMPLETED', 'paid', ((v_today_colombo - 2)::timestamp + TIME '08:25:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_3, v_sess_d2_cardio, 3, 'SEED-APPT-D2-03', NULL, 'NO_SHOW', 'pending', ((v_today_colombo - 2)::timestamp + TIME '08:40:00') AT TIME ZONE 'Asia/Colombo')
    ON CONFLICT (booking_reference) DO NOTHING;

    SELECT id INTO v_appt_d2_1 FROM public.appointments WHERE booking_reference = 'SEED-APPT-D2-01';
    SELECT id INTO v_appt_d2_2 FROM public.appointments WHERE booking_reference = 'SEED-APPT-D2-02';
    SELECT id INTO v_appt_d2_3 FROM public.appointments WHERE booking_reference = 'SEED-APPT-D2-03';

    -- Day -1 Dermatology Online
    INSERT INTO public.appointments (
        patient_id, session_id, appointment_number, booking_reference,
        reason_ciphertext, status, payment_status, booked_at
    ) VALUES
        (v_pat_1, v_sess_d1_derm, 1, 'SEED-APPT-D1-01', NULL, 'COMPLETED', 'paid', ((v_today_colombo - 1)::timestamp + TIME '12:00:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_4, v_sess_d1_derm, 2, 'SEED-APPT-D1-02', NULL, 'COMPLETED', 'paid', ((v_today_colombo - 1)::timestamp + TIME '12:30:00') AT TIME ZONE 'Asia/Colombo')
    ON CONFLICT (booking_reference) DO NOTHING;

    SELECT id INTO v_appt_d1_1 FROM public.appointments WHERE booking_reference = 'SEED-APPT-D1-01';
    SELECT id INTO v_appt_d1_2 FROM public.appointments WHERE booking_reference = 'SEED-APPT-D1-02';

    -- Today Morning General Practice (Completed)
    INSERT INTO public.appointments (
        patient_id, session_id, appointment_number, booking_reference,
        reason_ciphertext, status, payment_status, booked_at
    ) VALUES
        (v_pat_2, v_sess_today_gp_done, 1, 'SEED-APPT-TD-GP-01', NULL, 'COMPLETED', 'paid', (v_today_colombo::timestamp + TIME '07:10:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_3, v_sess_today_gp_done, 2, 'SEED-APPT-TD-GP-02', NULL, 'NO_SHOW', 'pending', (v_today_colombo::timestamp + TIME '07:20:00') AT TIME ZONE 'Asia/Colombo')
    ON CONFLICT (booking_reference) DO NOTHING;

    SELECT id INTO v_appt_today_gp_1 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-GP-01';
    SELECT id INTO v_appt_today_gp_2 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-GP-02';

    -- Today Live Cardiology Queue (Reception check-in / payment demo)
    INSERT INTO public.appointments (
        patient_id, session_id, appointment_number, booking_reference,
        reason_ciphertext, status, payment_status, booked_at
    ) VALUES
        (v_pat_1, v_sess_today_cardio_live, 1, 'SEED-APPT-TD-LIVE-01', NULL, 'COMPLETED', 'paid', (v_today_colombo::timestamp + TIME '09:00:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_2, v_sess_today_cardio_live, 2, 'SEED-APPT-TD-LIVE-02', NULL, 'IN_CONSULTATION', 'paid', (v_today_colombo::timestamp + TIME '09:10:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_3, v_sess_today_cardio_live, 3, 'SEED-APPT-TD-LIVE-03', NULL, 'ARRIVED', 'pending', (v_today_colombo::timestamp + TIME '09:20:00') AT TIME ZONE 'Asia/Colombo'),
        (v_pat_4, v_sess_today_cardio_live, 4, 'SEED-APPT-TD-LIVE-04', NULL, 'BOOKED', 'pending', (v_today_colombo::timestamp + TIME '09:30:00') AT TIME ZONE 'Asia/Colombo')
    ON CONFLICT (booking_reference) DO NOTHING;

    SELECT id INTO v_appt_today_live_1 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-LIVE-01';
    SELECT id INTO v_appt_today_live_2 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-LIVE-02';
    SELECT id INTO v_appt_today_live_3 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-LIVE-03';
    SELECT id INTO v_appt_today_live_4 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-LIVE-04';

    -- Today Evening Online Dermatology
    INSERT INTO public.appointments (
        patient_id, session_id, appointment_number, booking_reference,
        reason_ciphertext, status, payment_status, booked_at, cancelled_at
    ) VALUES
        (v_pat_1, v_sess_today_online, 1, 'SEED-APPT-TD-ON-01', NULL, 'BOOKED', 'paid', (v_today_colombo::timestamp + TIME '11:00:00') AT TIME ZONE 'Asia/Colombo', NULL),
        (v_pat_2, v_sess_today_online, 2, 'SEED-APPT-TD-ON-02', NULL, 'BOOKED', 'pending', (v_today_colombo::timestamp + TIME '11:15:00') AT TIME ZONE 'Asia/Colombo', NULL),
        (v_pat_3, v_sess_today_online, 3, 'SEED-APPT-TD-ON-03', NULL, 'CANCELLED', 'pending', (v_today_colombo::timestamp + TIME '11:25:00') AT TIME ZONE 'Asia/Colombo', (v_today_colombo::timestamp + TIME '12:00:00') AT TIME ZONE 'Asia/Colombo')
    ON CONFLICT (booking_reference) DO NOTHING;

    SELECT id INTO v_appt_today_online_1 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-ON-01';
    SELECT id INTO v_appt_today_online_2 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-ON-02';
    SELECT id INTO v_appt_today_online_3 FROM public.appointments WHERE booking_reference = 'SEED-APPT-TD-ON-03';

    -- Payments (CASH and CARD)
    INSERT INTO public.payments (
        appointment_id, amount, payment_method, payment_status, paid_at, recorded_by
    ) VALUES
        (v_appt_d2_1, 3500.00, 'CARD', 'paid', ((v_today_colombo - 2)::timestamp + TIME '09:15:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_d2_2, 3500.00, 'CASH', 'paid', ((v_today_colombo - 2)::timestamp + TIME '09:30:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_d1_1, 3000.00, 'CARD', 'paid', ((v_today_colombo - 1)::timestamp + TIME '14:15:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_d1_2, 3000.00, 'CARD', 'paid', ((v_today_colombo - 1)::timestamp + TIME '14:30:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_today_gp_1, 2500.00, 'CASH', 'paid', (v_today_colombo::timestamp + TIME '08:15:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_today_live_1, 3500.00, 'CARD', 'paid', (v_today_colombo::timestamp + TIME '10:35:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_today_live_2, 3500.00, 'CASH', 'paid', (v_today_colombo::timestamp + TIME '10:42:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id),
        (v_appt_today_online_1, 3000.00, 'CARD', 'paid', (v_today_colombo::timestamp + TIME '11:05:00') AT TIME ZONE 'Asia/Colombo', v_manager_user_id)
    ON CONFLICT (appointment_id) DO NOTHING;

    -- ------------------------------------------------------------------------
    -- 7. Seed Notices (FR-018: Published & Draft)
    -- ------------------------------------------------------------------------
    IF NOT EXISTS (SELECT 1 FROM public.notices WHERE title = 'Extended Cardiology Clinic Hours') THEN
        INSERT INTO public.notices (created_by, title, content, published, published_at)
        VALUES (
            v_manager_user_id,
            'Extended Cardiology Clinic Hours',
            'Morning and afternoon outpatient cardiology sessions in Room 101 now accept walk-in arrivals up to 30 minutes prior to closing.',
            TRUE,
            CURRENT_TIMESTAMP - INTERVAL '2 days'
        );
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.notices WHERE title = 'Online Consultation Check-In Reminder') THEN
        INSERT INTO public.notices (created_by, title, content, published, published_at)
        VALUES (
            v_manager_user_id,
            'Online Consultation Check-In Reminder',
            'Patients joining ONLINE sessions should open their appointment portal 10 minutes before their estimated token time.',
            TRUE,
            CURRENT_TIMESTAMP - INTERVAL '1 day'
        );
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.notices WHERE title = 'Upcoming Room 201 Maintenance Schedule') THEN
        INSERT INTO public.notices (created_by, title, content, published, published_at)
        VALUES (
            v_manager_user_id,
            'Upcoming Room 201 Maintenance Schedule',
            'Draft internal notice: HVAC calibration scheduled for next Sunday morning before 08:00.',
            FALSE,
            NULL
        );
    END IF;

    -- ------------------------------------------------------------------------
    -- 8. Seed Patient Feedback (FR-018 Moderation + FR-019 Ratings)
    -- ------------------------------------------------------------------------
    INSERT INTO public.feedback (appointment_id, doctor_id, rating, comment, status, created_at)
    VALUES
        (v_appt_d2_1, v_doc_1, 5, 'Very clear explanation and punctual consultation.', 'approved', CURRENT_TIMESTAMP - INTERVAL '2 days'),
        (v_appt_d2_2, v_doc_1, 4, 'Helpful cardiologist, minimal waiting room delay.', 'pending', CURRENT_TIMESTAMP - INTERVAL '1 day'),
        (v_appt_d1_1, v_doc_2, 5, 'Smooth online consultation and prompt follow-up guidance.', 'approved', CURRENT_TIMESTAMP - INTERVAL '1 day'),
        (v_appt_d1_2, v_doc_2, 3, 'Audio lagged briefly at start, resolved quickly.', 'hidden', CURRENT_TIMESTAMP - INTERVAL '18 hours'),
        (v_appt_today_gp_1, v_doc_3, 5, 'Thorough and courteous family physician.', 'approved', CURRENT_TIMESTAMP - INTERVAL '2 hours')
    ON CONFLICT (appointment_id) DO NOTHING;

    -- ------------------------------------------------------------------------
    -- 9. Seed Notifications for Manager & Customer Accounts (FR-016)
    -- ------------------------------------------------------------------------
    IF NOT EXISTS (
        SELECT 1 FROM public.notifications
        WHERE user_id = v_manager_user_id
          AND notification_type = 'SYSTEM_SUMMARY'
          AND message LIKE 'Today''s cardiology clinic%'
    ) THEN
        INSERT INTO public.notifications (user_id, notification_type, message, is_read, created_at)
        VALUES (
            v_manager_user_id,
            'SYSTEM_SUMMARY',
            'Today''s cardiology clinic in Room 101 currently has a 10-minute delay recorded.',
            FALSE,
            CURRENT_TIMESTAMP - INTERVAL '15 minutes'
        );
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM public.notifications
        WHERE user_id = v_cust_user_2
          AND notification_type = 'SESSION_DELAYED'
          AND message LIKE '%Dr. Kavinda Perera%delayed by 10 minutes%'
    ) THEN
        INSERT INTO public.notifications (user_id, notification_type, message, is_read, created_at)
        VALUES (
            v_cust_user_2,
            'SESSION_DELAYED',
            'Session on ' || v_today_colombo::text || ' with Dr. Kavinda Perera is delayed by 10 minutes. Updated estimated time for appointment #2: 10:50.',
            FALSE,
            CURRENT_TIMESTAMP - INTERVAL '10 minutes'
        );
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM public.notifications
        WHERE user_id = v_cust_user_3
          AND notification_type = 'SESSION_DELAYED'
          AND message LIKE '%Dr. Kavinda Perera%delayed by 10 minutes%'
    ) THEN
        INSERT INTO public.notifications (user_id, notification_type, message, is_read, created_at)
        VALUES (
            v_cust_user_3,
            'SESSION_DELAYED',
            'Session on ' || v_today_colombo::text || ' with Dr. Kavinda Perera is delayed by 10 minutes. Updated estimated time for appointment #3: 11:00.',
            TRUE,
            CURRENT_TIMESTAMP - INTERVAL '10 minutes'
        );
    END IF;
END;
$$;

COMMIT;
