-- DEC-005: BR-04 active statuses are BOOKED, ARRIVED and IN_CONSULTATION,
-- and CONFIRMED must not be introduced. The current status check (V2) does
-- not yet allow ARRIVED or IN_CONSULTATION, so only BOOKED is indexed here.
-- Those two statuses need a separate, approved schema change before they
-- can be added to this index.
DROP INDEX IF EXISTS appointments_one_active_per_patient_session;

CREATE UNIQUE INDEX appointments_one_active_per_patient_session
    ON appointments (patient_id, session_id)
    WHERE status = 'booked';
