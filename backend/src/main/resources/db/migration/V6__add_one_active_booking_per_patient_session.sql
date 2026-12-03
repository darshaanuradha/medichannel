-- BR-04: a patient can hold only one active appointment in a session.
-- Cancelled, completed and no-show appointments are not active, so they
-- do not block a new booking in the same session.
CREATE UNIQUE INDEX appointments_one_active_per_patient_session
    ON appointments (patient_id, session_id)
    WHERE status IN ('booked', 'confirmed');
