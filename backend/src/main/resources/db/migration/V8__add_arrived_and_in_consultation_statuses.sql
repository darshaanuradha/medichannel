-- DEC-005: the queue needs ARRIVED (patient checked in) and IN_CONSULTATION
-- (doctor has called the patient). Both are active statuses for BR-04.
-- CONFIRMED is deliberately not added (DEC-005).
ALTER TABLE appointments DROP CONSTRAINT appointments_status_check;

ALTER TABLE appointments
    ADD CONSTRAINT appointments_status_check
        CHECK (status IN (
            'booked', 'arrived', 'in_consultation',
            'confirmed', 'cancelled', 'completed', 'no_show'));

DROP INDEX IF EXISTS appointments_one_active_per_patient_session;

CREATE UNIQUE INDEX appointments_one_active_per_patient_session
    ON appointments (patient_id, session_id)
    WHERE status IN ('booked', 'arrived', 'in_consultation');
