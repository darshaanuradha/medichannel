-- V7 prepares the existing V2 domain schema for booking.
-- Flyway must execute this migration transactionally. Do not set
-- spring.flyway.execute-in-transaction=false or override executeInTransaction(false).
-- PostgreSQL transactional DDL then keeps the preflight, locks, DDL, and postflight
-- in one transaction; a failure rolls the entire migration back.

-- Fail clearly before attempting the table locks when a required V2 table is absent.
DO $required_tables$
DECLARE
    table_name TEXT;
BEGIN
    FOREACH table_name IN ARRAY ARRAY[
        'users',
        'patients',
        'specialisations',
        'doctors',
        'rooms',
        'sessions',
        'appointments',
        'payments'
    ]
    LOOP
        IF to_regclass(format('public.%I', table_name)) IS NULL THEN
            RAISE EXCEPTION 'V7 preflight failed: required table public.% is missing',
                table_name;
        END IF;
    END LOOP;
END;
$required_tables$;

-- Serialize the preflight and schema changes against all session and appointment writes.
-- These locks remain held until the Flyway transaction commits or rolls back.
LOCK TABLE public.sessions, public.appointments IN ACCESS EXCLUSIVE MODE;

-- Catalog and constraint preflight. In particular, room_id must still be NOT NULL here.
DO $schema_preflight$
DECLARE
    column_definition RECORD;
    constraint_definition RECORD;
    preserved_check RECORD;
    foreign_key_definition RECORD;
    actual_constraint_definition TEXT;
BEGIN
    FOR column_definition IN
        SELECT required.table_name,
               required.column_name,
               required.expected_type,
               required.expected_not_null,
               attribute.attname IS NOT NULL AS column_exists,
               pg_catalog.format_type(attribute.atttypid, attribute.atttypmod) AS actual_type,
               attribute.attnotnull AS actual_not_null
        FROM (
            VALUES
                ('users', 'id', 'bigint', TRUE),
                ('patients', 'id', 'bigint', TRUE),
                ('patients', 'user_id', 'bigint', TRUE),
                ('specialisations', 'id', 'bigint', TRUE),
                ('doctors', 'id', 'bigint', TRUE),
                ('doctors', 'user_id', 'bigint', TRUE),
                ('doctors', 'specialisation_id', 'bigint', TRUE),
                ('rooms', 'id', 'bigint', TRUE),
                ('sessions', 'id', 'bigint', TRUE),
                ('sessions', 'doctor_id', 'bigint', TRUE),
                ('sessions', 'room_id', 'bigint', TRUE),
                ('sessions', 'session_date', 'date', TRUE),
                ('sessions', 'start_time', 'time without time zone', TRUE),
                ('sessions', 'end_time', 'time without time zone', TRUE),
                ('sessions', 'session_type', 'character varying(50)', TRUE),
                ('sessions', 'max_patients', 'integer', TRUE),
                ('sessions', 'minutes_per_patient', 'integer', TRUE),
                ('sessions', 'fee', 'numeric(12,2)', TRUE),
                ('sessions', 'delay_minutes', 'integer', TRUE),
                ('sessions', 'next_appointment_number', 'integer', TRUE),
                ('sessions', 'current_appointment_number', 'integer', TRUE),
                ('sessions', 'status', 'character varying(30)', TRUE),
                ('appointments', 'id', 'bigint', TRUE),
                ('appointments', 'patient_id', 'bigint', TRUE),
                ('appointments', 'session_id', 'bigint', TRUE),
                ('appointments', 'appointment_number', 'integer', TRUE),
                ('appointments', 'booking_reference', 'character varying(100)', TRUE),
                ('appointments', 'reason_ciphertext', 'text', FALSE),
                ('appointments', 'status', 'character varying(30)', TRUE),
                ('appointments', 'payment_status', 'character varying(30)', TRUE),
                ('appointments', 'booked_at', 'timestamp with time zone', TRUE),
                ('appointments', 'cancelled_at', 'timestamp with time zone', FALSE),
                ('payments', 'id', 'bigint', TRUE),
                ('payments', 'appointment_id', 'bigint', TRUE),
                ('payments', 'amount', 'numeric(12,2)', TRUE),
                ('payments', 'payment_method', 'character varying(40)', TRUE),
                ('payments', 'payment_status', 'character varying(30)', TRUE),
                ('payments', 'paid_at', 'timestamp with time zone', FALSE),
                ('payments', 'recorded_by', 'bigint', FALSE)
        ) AS required(table_name, column_name, expected_type, expected_not_null)
        LEFT JOIN pg_catalog.pg_class AS relation
            ON relation.relnamespace = 'public'::regnamespace
            AND relation.relname = required.table_name
            AND relation.relkind IN ('r', 'p')
        LEFT JOIN pg_catalog.pg_attribute AS attribute
            ON attribute.attrelid = relation.oid
            AND attribute.attname = required.column_name
            AND attribute.attnum > 0
            AND NOT attribute.attisdropped
    LOOP
        IF NOT column_definition.column_exists THEN
            RAISE EXCEPTION 'V7 preflight failed: required column public.%.% is missing',
                column_definition.table_name,
                column_definition.column_name;
        END IF;

        IF column_definition.actual_type IS DISTINCT FROM column_definition.expected_type THEN
            RAISE EXCEPTION
                'V7 preflight failed: public.%.% has type %, expected %',
                column_definition.table_name,
                column_definition.column_name,
                column_definition.actual_type,
                column_definition.expected_type;
        END IF;

        IF column_definition.actual_not_null
                IS DISTINCT FROM column_definition.expected_not_null THEN
            RAISE EXCEPTION
                'V7 preflight failed: public.%.% has unexpected NOT NULL setting',
                column_definition.table_name,
                column_definition.column_name;
        END IF;
    END LOOP;

    FOR constraint_definition IN
        SELECT required.table_name, required.constraint_name, required.constraint_type
        FROM (
            VALUES
                ('sessions', 'sessions_time_check', 'c'),
                ('sessions', 'sessions_capacity_check', 'c'),
                ('sessions', 'sessions_slot_duration_check', 'c'),
                ('sessions', 'sessions_fee_check', 'c'),
                ('sessions', 'sessions_delay_check', 'c'),
                ('sessions', 'sessions_appointment_counter_check', 'c'),
                ('sessions', 'sessions_status_check', 'c'),
                ('appointments', 'appointments_session_number_unique', 'u'),
                ('appointments', 'appointments_number_check', 'c'),
                ('appointments', 'appointments_status_check', 'c'),
                ('appointments', 'appointments_payment_status_check', 'c'),
                ('payments', 'payments_amount_check', 'c'),
                ('payments', 'payments_status_check', 'c')
        ) AS required(table_name, constraint_name, constraint_type)
    LOOP
        IF NOT EXISTS (
            SELECT 1
            FROM pg_catalog.pg_constraint AS constraint_row
            WHERE constraint_row.conrelid =
                    to_regclass(format('public.%I', constraint_definition.table_name))
                AND constraint_row.conname = constraint_definition.constraint_name
                AND constraint_row.contype::TEXT = constraint_definition.constraint_type
                AND constraint_row.convalidated
                AND NOT constraint_row.condeferrable
                AND NOT constraint_row.condeferred
        ) THEN
            RAISE EXCEPTION
                'V7 preflight failed: required validated constraint public.%.% is missing or has changed type',
                constraint_definition.table_name,
                constraint_definition.constraint_name;
        END IF;
    END LOOP;

    -- Check preserved V2 CHECK definitions without case-folding string literals.
    -- Formatting and known deparser-added casts are normalized; other differences fail closed.
    FOR preserved_check IN
        SELECT required.table_name,
               required.constraint_name,
               required.expected_definition
        FROM (
            VALUES
                ('sessions', 'sessions_time_check', 'CHECKend_time>start_time'),
                ('sessions', 'sessions_fee_check', 'CHECKfee>=0'),
                ('sessions', 'sessions_delay_check', 'CHECKdelay_minutes>=0'),
                ('appointments', 'appointments_number_check', 'CHECKappointment_number>0'),
                ('appointments', 'appointments_payment_status_check',
                    'CHECKpayment_status=ANYARRAY[''pending'',''paid'',''partially_paid'',''refunded'',''failed'']'),
                ('payments', 'payments_amount_check', 'CHECKamount>=0'),
                ('payments', 'payments_status_check',
                    'CHECKpayment_status=ANYARRAY[''pending'',''paid'',''failed'',''refunded'',''cancelled'']')
        ) AS required(table_name, constraint_name, expected_definition)
    LOOP
        SELECT regexp_replace(
                   regexp_replace(
                       pg_catalog.pg_get_constraintdef(constraint_row.oid),
                       E'::(character varying|varchar|text|numeric|integer|bigint|smallint)(\\[\\])?',
                       '',
                       'g'
                   ),
                   '[[:space:]()]',
                   '',
                   'g'
               )
        INTO actual_constraint_definition
        FROM pg_catalog.pg_constraint AS constraint_row
        WHERE constraint_row.conrelid =
                to_regclass(format('public.%I', preserved_check.table_name))
            AND constraint_row.conname = preserved_check.constraint_name
            AND constraint_row.contype = 'c'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred;

        IF actual_constraint_definition IS DISTINCT FROM preserved_check.expected_definition THEN
            RAISE EXCEPTION
                'V7 preflight failed: preserved CHECK constraint public.%.% differs from V2',
                preserved_check.table_name,
                preserved_check.constraint_name;
        END IF;
    END LOOP;

    IF EXISTS (
        SELECT required.table_name
        FROM (
            VALUES
                ('users', 'id'),
                ('patients', 'id'),
                ('specialisations', 'id'),
                ('doctors', 'id'),
                ('rooms', 'id'),
                ('sessions', 'id'),
                ('appointments', 'id'),
                ('payments', 'id')
        ) AS required(table_name, column_name)
        WHERE NOT EXISTS (
            SELECT 1
            FROM pg_catalog.pg_constraint AS constraint_row
            JOIN pg_catalog.pg_attribute AS attribute
                ON attribute.attrelid = constraint_row.conrelid
                AND attribute.attname = required.column_name
                AND attribute.attnum > 0
                AND NOT attribute.attisdropped
            WHERE constraint_row.conrelid =
                    to_regclass(format('public.%I', required.table_name))
                AND constraint_row.contype = 'p'
                AND constraint_row.convalidated
                AND NOT constraint_row.condeferrable
                AND NOT constraint_row.condeferred
                AND constraint_row.conkey = ARRAY[attribute.attnum]
        )
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: a required V2 primary key is missing or differs from its id column';
    END IF;

    -- Check the V2 counter rule semantically and leave it untouched throughout V7.
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        WHERE constraint_row.conrelid = 'public.sessions'::regclass
            AND constraint_row.conname = 'sessions_appointment_counter_check'
            AND constraint_row.contype = 'c'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND regexp_replace(
                pg_catalog.pg_get_constraintdef(constraint_row.oid),
                '[[:space:]()]',
                '',
                'g'
            ) = 'CHECKnext_appointment_number>0ANDcurrent_appointment_number>=0ANDcurrent_appointment_number<=max_patients'
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: sessions_appointment_counter_check does not match the V2 definition';
    END IF;

    -- Preserve and verify the exact unconditional appointment-number unique constraint.
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        JOIN pg_catalog.pg_attribute AS session_attribute
            ON session_attribute.attrelid = constraint_row.conrelid
            AND session_attribute.attname = 'session_id'
            AND session_attribute.attnum > 0
            AND NOT session_attribute.attisdropped
        JOIN pg_catalog.pg_attribute AS number_attribute
            ON number_attribute.attrelid = constraint_row.conrelid
            AND number_attribute.attname = 'appointment_number'
            AND number_attribute.attnum > 0
            AND NOT number_attribute.attisdropped
        WHERE constraint_row.conrelid = 'public.appointments'::regclass
            AND constraint_row.conname = 'appointments_session_number_unique'
            AND constraint_row.contype = 'u'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND constraint_row.conkey =
                ARRAY[session_attribute.attnum, number_attribute.attnum]
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: appointments_session_number_unique is not UNIQUE(session_id, appointment_number)';
    END IF;

    -- V2 declares booking_reference UNIQUE inline, so do not depend on a generated name.
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        JOIN pg_catalog.pg_attribute AS reference_attribute
            ON reference_attribute.attrelid = constraint_row.conrelid
            AND reference_attribute.attname = 'booking_reference'
            AND reference_attribute.attnum > 0
            AND NOT reference_attribute.attisdropped
        WHERE constraint_row.conrelid = 'public.appointments'::regclass
            AND constraint_row.contype = 'u'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND constraint_row.conkey = ARRAY[reference_attribute.attnum]
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: no validated unique constraint exists on appointments.booking_reference';
    END IF;

    FOR foreign_key_definition IN
        SELECT required.table_name,
               required.constraint_name,
               required.local_column,
               required.referenced_table,
               required.referenced_column,
               required.delete_action,
               required.update_action
        FROM (
            VALUES
                ('patients', 'patients_user_fk', 'user_id', 'users', 'id', 'c', 'a'),
                ('doctors', 'doctors_user_fk', 'user_id', 'users', 'id', 'c', 'a'),
                ('doctors', 'doctors_specialisation_fk', 'specialisation_id', 'specialisations', 'id', 'r', 'a'),
                ('sessions', 'sessions_doctor_fk', 'doctor_id', 'doctors', 'id', 'r', 'a'),
                ('sessions', 'sessions_room_fk', 'room_id', 'rooms', 'id', 'r', 'a'),
                ('appointments', 'appointments_patient_fk', 'patient_id', 'patients', 'id', 'r', 'a'),
                ('appointments', 'appointments_session_fk', 'session_id', 'sessions', 'id', 'r', 'a'),
                ('payments', 'payments_appointment_fk', 'appointment_id', 'appointments', 'id', 'r', 'a'),
                ('payments', 'payments_recorded_by_fk', 'recorded_by', 'users', 'id', 'n', 'a')
        ) AS required(
            table_name,
            constraint_name,
            local_column,
            referenced_table,
            referenced_column,
            delete_action,
            update_action
        )
    LOOP
        IF NOT EXISTS (
            SELECT 1
            FROM pg_catalog.pg_constraint AS constraint_row
            JOIN pg_catalog.pg_attribute AS local_attribute
                ON local_attribute.attrelid = constraint_row.conrelid
                AND local_attribute.attname = foreign_key_definition.local_column
                AND local_attribute.attnum > 0
                AND NOT local_attribute.attisdropped
            JOIN pg_catalog.pg_attribute AS referenced_attribute
                ON referenced_attribute.attrelid = constraint_row.confrelid
                AND referenced_attribute.attname = foreign_key_definition.referenced_column
                AND referenced_attribute.attnum > 0
                AND NOT referenced_attribute.attisdropped
            WHERE constraint_row.conrelid =
                    to_regclass(format('public.%I', foreign_key_definition.table_name))
                AND constraint_row.conname = foreign_key_definition.constraint_name
                AND constraint_row.contype = 'f'
                AND constraint_row.confrelid =
                    to_regclass(format('public.%I', foreign_key_definition.referenced_table))
                AND constraint_row.conkey = ARRAY[local_attribute.attnum]
                AND constraint_row.confkey = ARRAY[referenced_attribute.attnum]
                AND constraint_row.confdeltype::TEXT = foreign_key_definition.delete_action
                AND constraint_row.confupdtype::TEXT = foreign_key_definition.update_action
                AND constraint_row.confmatchtype = 's'
                AND constraint_row.convalidated
                AND NOT constraint_row.condeferrable
                AND NOT constraint_row.condeferred
        ) THEN
            RAISE EXCEPTION
                'V7 preflight failed: required validated foreign key public.%.% is missing or differs from V2',
                foreign_key_definition.table_name,
                foreign_key_definition.constraint_name;
        END IF;
    END LOOP;

    IF to_regclass('public.appointments_one_active_patient_per_session') IS NOT NULL THEN
        RAISE EXCEPTION
            'V7 preflight failed: unexpected pre-existing index appointments_one_active_patient_per_session';
    END IF;
END;
$schema_preflight$;

-- Data preflight. No appointment rows are deleted or remapped. Capacity checks
-- include every status, including cancelled appointments.
DO $data_preflight$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM public.appointments
        WHERE upper(status) = 'CONFIRMED'
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: legacy CONFIRMED appointments require an explicit approved mapping';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions
        WHERE upper(session_type) NOT IN ('PHYSICAL', 'ONLINE')
            OR upper(status) NOT IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
            OR max_patients NOT BETWEEN 1 AND 60
            OR minutes_per_patient NOT BETWEEN 5 AND 30
            OR end_time <= start_time
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: unsupported session type/status or invalid capacity, duration, or time range';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions
        WHERE fee < 0 OR delay_minutes < 0
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: session fee and delay_minutes must be non-negative';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.appointments
        WHERE upper(status) NOT IN (
            'BOOKED',
            'ARRIVED',
            'IN_CONSULTATION',
            'CANCELLED',
            'COMPLETED',
            'NO_SHOW'
        )
            OR payment_status NOT IN ('pending', 'paid', 'partially_paid', 'refunded', 'failed')
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: unsupported appointment or appointment payment status';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.payments
        WHERE payment_status NOT IN ('pending', 'paid', 'failed', 'refunded', 'cancelled')
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: unsupported payment transaction status';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.payments
        WHERE amount < 0
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: payment amounts must be non-negative';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.appointments AS appointment
        JOIN public.sessions AS session_row
            ON session_row.id = appointment.session_id
        WHERE appointment.appointment_number < 1
            OR appointment.appointment_number > session_row.max_patients
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: an appointment number is outside 1..session capacity';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.appointments
        WHERE booking_reference IS NULL
    ) OR EXISTS (
        SELECT booking_reference
        FROM public.appointments
        GROUP BY booking_reference
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: booking references must be non-null and unique';
    END IF;

    IF EXISTS (
        SELECT session_id, appointment_number
        FROM public.appointments
        GROUP BY session_id, appointment_number
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: duplicate appointment numbers exist within a session';
    END IF;

    IF EXISTS (
        SELECT patient_id, session_id
        FROM public.appointments
        WHERE upper(status) IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION')
        GROUP BY patient_id, session_id
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: duplicate active appointments exist for a patient and session';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions AS session_row
        WHERE (upper(session_row.session_type) = 'PHYSICAL' AND session_row.room_id IS NULL)
            OR (
                session_row.room_id IS NOT NULL
                AND NOT EXISTS (
                    SELECT 1
                    FROM public.rooms AS room
                    WHERE room.id = session_row.room_id
                )
            )
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: a physical session has no room or a session references a missing room';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions AS session_row
        WHERE NOT EXISTS (
            SELECT 1
            FROM public.doctors AS doctor
            WHERE doctor.id = session_row.doctor_id
        )
    ) OR EXISTS (
        SELECT 1
        FROM public.appointments AS appointment
        WHERE NOT EXISTS (
            SELECT 1
            FROM public.patients AS patient
            WHERE patient.id = appointment.patient_id
        ) OR NOT EXISTS (
            SELECT 1
            FROM public.sessions AS session_row
            WHERE session_row.id = appointment.session_id
        )
    ) OR EXISTS (
        SELECT 1
        FROM public.patients AS patient
        WHERE NOT EXISTS (
            SELECT 1
            FROM public.users AS account
            WHERE account.id = patient.user_id
        )
    ) OR EXISTS (
        SELECT 1
        FROM public.doctors AS doctor
        WHERE NOT EXISTS (
            SELECT 1
            FROM public.users AS account
            WHERE account.id = doctor.user_id
        ) OR NOT EXISTS (
            SELECT 1
            FROM public.specialisations AS specialisation
            WHERE specialisation.id = doctor.specialisation_id
        )
    ) OR EXISTS (
        SELECT 1
        FROM public.payments AS payment
        WHERE NOT EXISTS (
            SELECT 1
            FROM public.appointments AS appointment
            WHERE appointment.id = payment.appointment_id
        ) OR (
            payment.recorded_by IS NOT NULL
            AND NOT EXISTS (
                SELECT 1
                FROM public.users AS account
                WHERE account.id = payment.recorded_by
            )
        )
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: orphaned patient, doctor, session, appointment, or payment relationship found';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions AS first_session
        JOIN public.sessions AS second_session
            ON first_session.id < second_session.id
            AND first_session.session_date = second_session.session_date
            AND first_session.start_time < second_session.end_time
            AND second_session.start_time < first_session.end_time
            AND first_session.doctor_id = second_session.doctor_id
        WHERE upper(first_session.status) IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS')
            AND upper(second_session.status) IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS')
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: overlapping active sessions exist for a doctor';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.sessions AS first_session
        JOIN public.sessions AS second_session
            ON first_session.id < second_session.id
            AND first_session.session_date = second_session.session_date
            AND first_session.start_time < second_session.end_time
            AND second_session.start_time < first_session.end_time
            AND first_session.room_id = second_session.room_id
        WHERE upper(first_session.session_type) = 'PHYSICAL'
            AND upper(second_session.session_type) = 'PHYSICAL'
            AND upper(first_session.status) IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS')
            AND upper(second_session.status) IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS')
    ) THEN
        RAISE EXCEPTION
            'V7 preflight failed: overlapping active physical sessions exist for a room';
    END IF;
END;
$data_preflight$;

-- DDL: normalize supported legacy session and appointment status/type casing.
-- CONFIRMED was rejected above and is never converted or deleted.
ALTER TABLE public.sessions
    DROP CONSTRAINT sessions_status_check,
    DROP CONSTRAINT sessions_capacity_check,
    DROP CONSTRAINT sessions_slot_duration_check;

ALTER TABLE public.appointments
    DROP CONSTRAINT appointments_status_check;

UPDATE public.sessions
SET session_type = upper(session_type),
    status = upper(status);

UPDATE public.appointments
SET status = upper(status);

-- DDL: permit room_id to be NULL; PHYSICAL sessions remain required to have a room.
ALTER TABLE public.sessions
    ALTER COLUMN room_id DROP NOT NULL,
    ALTER COLUMN status SET DEFAULT 'SCHEDULED',
    ADD CONSTRAINT sessions_type_check
        CHECK (session_type IN ('PHYSICAL', 'ONLINE')),
    ADD CONSTRAINT sessions_room_type_check
        CHECK (session_type <> 'PHYSICAL' OR room_id IS NOT NULL),
    ADD CONSTRAINT sessions_capacity_check
        CHECK (max_patients BETWEEN 1 AND 60),
    ADD CONSTRAINT sessions_slot_duration_check
        CHECK (minutes_per_patient BETWEEN 5 AND 30),
    ADD CONSTRAINT sessions_status_check
        CHECK (status IN ('OPEN', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'));

ALTER TABLE public.appointments
    ALTER COLUMN status SET DEFAULT 'BOOKED',
    ADD CONSTRAINT appointments_status_check
        CHECK (status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION', 'COMPLETED', 'NO_SHOW', 'CANCELLED'));

-- DDL: active appointment uniqueness only; permanent number uniqueness remains
-- the existing unconditional appointments_session_number_unique constraint.
CREATE UNIQUE INDEX appointments_one_active_patient_per_session
    ON public.appointments (patient_id, session_id)
    WHERE status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION');

-- Postflight assertions: verify the room nullability change, retained V2 invariants,
-- and all new constraints and the active-appointment index.
DO $postflight$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_attribute AS attribute
        WHERE attribute.attrelid = 'public.sessions'::regclass
            AND attribute.attname = 'room_id'
            AND attribute.attnum > 0
            AND NOT attribute.attisdropped
            AND NOT attribute.attnotnull
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: sessions.room_id is not nullable';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        WHERE constraint_row.conrelid = 'public.sessions'::regclass
            AND constraint_row.conname = 'sessions_appointment_counter_check'
            AND constraint_row.contype = 'c'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND regexp_replace(
                pg_catalog.pg_get_constraintdef(constraint_row.oid),
                '[[:space:]()]',
                '',
                'g'
            ) = 'CHECKnext_appointment_number>0ANDcurrent_appointment_number>=0ANDcurrent_appointment_number<=max_patients'
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: sessions_appointment_counter_check was changed or lost';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        JOIN pg_catalog.pg_attribute AS session_attribute
            ON session_attribute.attrelid = constraint_row.conrelid
            AND session_attribute.attname = 'session_id'
            AND session_attribute.attnum > 0
            AND NOT session_attribute.attisdropped
        JOIN pg_catalog.pg_attribute AS number_attribute
            ON number_attribute.attrelid = constraint_row.conrelid
            AND number_attribute.attname = 'appointment_number'
            AND number_attribute.attnum > 0
            AND NOT number_attribute.attisdropped
        WHERE constraint_row.conrelid = 'public.appointments'::regclass
            AND constraint_row.conname = 'appointments_session_number_unique'
            AND constraint_row.contype = 'u'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND constraint_row.conkey =
                ARRAY[session_attribute.attnum, number_attribute.attnum]
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: permanent unconditional appointment-number uniqueness is missing';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_constraint AS constraint_row
        JOIN pg_catalog.pg_attribute AS reference_attribute
            ON reference_attribute.attrelid = constraint_row.conrelid
            AND reference_attribute.attname = 'booking_reference'
            AND reference_attribute.attnum > 0
            AND NOT reference_attribute.attisdropped
        WHERE constraint_row.conrelid = 'public.appointments'::regclass
            AND constraint_row.contype = 'u'
            AND constraint_row.convalidated
            AND NOT constraint_row.condeferrable
            AND NOT constraint_row.condeferred
            AND constraint_row.conkey = ARRAY[reference_attribute.attnum]
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: permanent booking-reference uniqueness is missing';
    END IF;

    IF EXISTS (
        SELECT required.table_name, required.constraint_name
        FROM (
            VALUES
                ('sessions', 'sessions_type_check'),
                ('sessions', 'sessions_room_type_check'),
                ('sessions', 'sessions_capacity_check'),
                ('sessions', 'sessions_slot_duration_check'),
                ('sessions', 'sessions_status_check'),
                ('appointments', 'appointments_status_check')
        ) AS required(table_name, constraint_name)
        WHERE NOT EXISTS (
            SELECT 1
            FROM pg_catalog.pg_constraint AS constraint_row
            WHERE constraint_row.conrelid =
                    to_regclass(format('public.%I', required.table_name))
                AND constraint_row.conname = required.constraint_name
                AND constraint_row.contype = 'c'
                AND constraint_row.convalidated
        )
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: one or more new booking/session checks are missing or unvalidated';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_class AS index_relation
        JOIN pg_catalog.pg_index AS index_definition
            ON index_definition.indexrelid = index_relation.oid
        JOIN pg_catalog.pg_attribute AS patient_attribute
            ON patient_attribute.attrelid = index_definition.indrelid
            AND patient_attribute.attname = 'patient_id'
            AND patient_attribute.attnum > 0
            AND NOT patient_attribute.attisdropped
        JOIN pg_catalog.pg_attribute AS session_attribute
            ON session_attribute.attrelid = index_definition.indrelid
            AND session_attribute.attname = 'session_id'
            AND session_attribute.attnum > 0
            AND NOT session_attribute.attisdropped
        WHERE index_relation.relnamespace = 'public'::regnamespace
            AND index_relation.relname = 'appointments_one_active_patient_per_session'
            AND index_definition.indrelid = 'public.appointments'::regclass
            AND index_definition.indisunique
            AND index_definition.indisvalid
            AND index_definition.indpred IS NOT NULL
            AND index_definition.indnatts = 2
            AND pg_catalog.pg_get_indexdef(index_definition.indexrelid, 1, TRUE) = 'patient_id'
            AND pg_catalog.pg_get_indexdef(index_definition.indexrelid, 2, TRUE) = 'session_id'
            AND regexp_replace(
                regexp_replace(
                    pg_catalog.pg_get_expr(
                        index_definition.indpred,
                        index_definition.indrelid
                    ),
                    E'::(character varying|varchar|text)(\\[\\])?',
                    '',
                    'g'
                ),
                '[[:space:]()]',
                '',
                'g'
            ) = 'status=ANYARRAY[''BOOKED'',''ARRIVED'',''IN_CONSULTATION'']'
    ) THEN
        RAISE EXCEPTION
            'V7 postflight failed: active patient/session unique index is missing, invalid, or not partial';
    END IF;
END;
$postflight$;
