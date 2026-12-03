# DR-03 Booking Allocation — Proposal for Approval

**Status:** PROPOSED. Not approved. No code, migration or API path in this document is established until Team Lead approval (TL-01, TL-03) is recorded.
**Owner:** Developer 2
**Contract:** [doctor-task-contracts.md](doctor-task-contracts.md#dr-03--build-transactional-appointment-allocation-engine)

## 1. Rules this design must satisfy

From the [assignment specification](../assignment/assignment-specification.md):

- **BR-03:** Numbers start at 1 in each session, are unique, never reused, and never exceed `max_patients`, even when two patients book the last number at the same time.
- **BR-04:** A patient has only one active appointment in a session.
- **BR-05:** Booking closes 1 hour before a physical session and 30 minutes before an online session.
- **BR-06:** Estimated time = start time + (appointment number − 1) × minutes per patient + session delay.
- **BR-07:** An unpaid appointment can be cancelled until 3 hours before the session. Cancelled appointments are kept, not deleted.

## 2. What the current schema already gives

From `database/schema.sql` (V2 source; V1–V5 are immutable):

- `sessions` has `max_patients`, `minutes_per_patient`, `delay_minutes`, `next_appointment_number` and `current_appointment_number`.
- `appointments` has `UNIQUE (session_id, appointment_number)` and `appointment_number > 0`.

What is missing: no check that stops two active bookings for one patient in one session (BR-04), and no check that the number stays within `max_patients` (BR-03). These need a new forward migration, which is a TL-03 decision.

## 3. Proposed allocation method (for review)

1. In one database transaction, lock the session row (`SELECT … FOR UPDATE`) so that simultaneous bookings for the same session run one at a time.
2. Check the booking cutoff (BR-05) against the current time in `Asia/Colombo`.
3. Check that the patient has no active appointment in this session (BR-04).
4. If `next_appointment_number` is greater than `max_patients`, reject with "session full".
5. Otherwise use `next_appointment_number` as the new number, increase the counter by one, and insert the appointment.
6. Commit. Any failure rolls everything back, so no number is used twice or skipped.

Why this method: the counter only goes up, so cancelled numbers are never reused (BR-03). The row lock handles the last-slot race.

Estimate (BR-06) is calculated from the session's start time, the appointment number, `minutes_per_patient` and `delay_minutes`.

## 4. Open decisions for Team Lead / maintainer

1. **Migration:** Approve a new forward migration adding a partial unique index for active bookings per patient and session (BR-04). Name and version to be set by TL-03.
2. **Active status values:** Which `appointments.status` values count as active? The current check allows values that need review against BR-07.
3. **Idempotency:** Should a repeated booking request with the same key return the existing booking? Not decided.
4. **API shape:** Paths, request and response fields, and error codes are not defined. Waiting on TL-01.
5. **Who calls it:** Customer booking (Developer 1) calls this service. Confirm the service boundary.

## 5. Tests that must exist before this is done

- Two concurrent requests for the last number: exactly one succeeds.
- Duplicate active booking by the same patient: rejected.
- Booking at the exact cutoff and one second after, for physical and online sessions.
- Estimate for the first and a later number, with and without delay.
- Cancelled appointment keeps its number; the next booking takes a new number.
- Database-backed tests run only on an approved disposable database.
