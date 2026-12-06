-- Forward-only migration reconciling public.appointments with DEC-005, BR-04, and BR-08.
-- Existing migrations V1-V6 remain unmodified.

UPDATE public.appointments
SET status = CASE LOWER(status)
    WHEN 'booked' THEN 'BOOKED'
    WHEN 'confirmed' THEN 'BOOKED'
    WHEN 'arrived' THEN 'ARRIVED'
    WHEN 'in_consultation' THEN 'IN_CONSULTATION'
    WHEN 'completed' THEN 'COMPLETED'
    WHEN 'cancelled' THEN 'CANCELLED'
    WHEN 'no_show' THEN 'NO_SHOW'
    ELSE UPPER(status)
END
WHERE status <> UPPER(status) OR LOWER(status) = 'confirmed';

UPDATE public.appointments
SET payment_status = UPPER(payment_status)
WHERE payment_status <> UPPER(payment_status);

ALTER TABLE public.appointments
    ALTER COLUMN status SET DEFAULT 'BOOKED';

ALTER TABLE public.appointments
    ALTER COLUMN payment_status SET DEFAULT 'PENDING';

ALTER TABLE public.appointments
    DROP CONSTRAINT IF EXISTS appointments_status_check;

ALTER TABLE public.appointments
    ADD CONSTRAINT appointments_status_check
        CHECK (status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW'));

ALTER TABLE public.appointments
    DROP CONSTRAINT IF EXISTS appointments_payment_status_check;

ALTER TABLE public.appointments
    ADD CONSTRAINT appointments_payment_status_check
        CHECK (payment_status IN ('PENDING', 'PAID', 'PARTIALLY_PAID', 'REFUNDED', 'FAILED'));

-- BR-04: At most one active appointment per patient per session; terminal states allow re-booking.
CREATE UNIQUE INDEX IF NOT EXISTS ux_appointments_active_patient_session
    ON public.appointments (patient_id, session_id)
    WHERE status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION');
