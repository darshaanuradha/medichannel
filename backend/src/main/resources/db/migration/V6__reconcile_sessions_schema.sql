-- Forward-only migration reconciling public.sessions with BR-01 and DEC-005.
-- Existing migrations V1-V5 remain unmodified.

ALTER TABLE public.sessions
    ALTER COLUMN room_id DROP NOT NULL;

UPDATE public.sessions
SET status = UPPER(status)
WHERE status IN ('scheduled', 'open', 'in_progress', 'completed', 'cancelled');

UPDATE public.sessions
SET session_type = UPPER(session_type)
WHERE session_type IN ('physical', 'online');

ALTER TABLE public.sessions
    ALTER COLUMN status SET DEFAULT 'SCHEDULED';

ALTER TABLE public.sessions
    DROP CONSTRAINT IF EXISTS sessions_status_check;

ALTER TABLE public.sessions
    ADD CONSTRAINT sessions_status_check
        CHECK (status IN ('SCHEDULED', 'OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'));

ALTER TABLE public.sessions
    DROP CONSTRAINT IF EXISTS sessions_type_check;

ALTER TABLE public.sessions
    ADD CONSTRAINT sessions_type_check
        CHECK (session_type IN ('PHYSICAL', 'ONLINE'));

ALTER TABLE public.sessions
    DROP CONSTRAINT IF EXISTS sessions_room_type_check;

ALTER TABLE public.sessions
    ADD CONSTRAINT sessions_room_type_check
        CHECK (
            (session_type = 'PHYSICAL' AND room_id IS NOT NULL)
            OR (session_type = 'ONLINE' AND room_id IS NULL)
        );

ALTER TABLE public.sessions
    DROP CONSTRAINT IF EXISTS sessions_capacity_check;

ALTER TABLE public.sessions
    ADD CONSTRAINT sessions_capacity_check
        CHECK (max_patients BETWEEN 1 AND 60);

ALTER TABLE public.sessions
    DROP CONSTRAINT IF EXISTS sessions_slot_duration_check;

ALTER TABLE public.sessions
    ADD CONSTRAINT sessions_slot_duration_check
        CHECK (minutes_per_patient BETWEEN 5 AND 30);

CREATE INDEX IF NOT EXISTS idx_sessions_date_type_status
    ON public.sessions (session_date, session_type, status);
