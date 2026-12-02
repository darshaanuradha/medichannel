# DOCTOR Workflow Manual

**Owner:** Developer 2
**Source contract:** [doctor-task-contracts.md](doctor-task-contracts.md)
**Plan:** [doctor-implementation-plan.md](doctor-implementation-plan.md)

This manual describes what a signed-in DOCTOR can do today, which API paths
serve each action, and what is verified. It does not claim anything the tests
do not cover. Credentials and real health data must never be added here.

## 1. Signing in as a doctor

1. Sign in through the normal login page with an account whose role is `DOCTOR`.
   The app sends DOCTOR users to `/doctor/dashboard`.
2. A DOCTOR account also needs an active row in `doctors` linked to the user.
   Without it every doctor API returns `404 Doctor profile not found`.
3. Accounts are created by the team, never by this manual. Test accounts must be
   synthetic and must live in a disposable or development database.

## 2. Pages

| Page | What it does | Status |
|---|---|---|
| `/doctor/dashboard` | Counts of assigned, today's, upcoming and completed sessions, and today's list. | Built. Uses the first 50 sessions only; a note appears when more exist. |
| `/doctor/appointments` | Lists the doctor's sessions and their appointments. Start/end a session, call the next patient, mark arrived, complete or mark no-show, open the consultation panel. | Built. Queue status refreshes after each action. Chat refreshes every 5 seconds (polling). |
| `/doctor/patients` | Explains that patient names are not shown. | Placeholder by design. See limitations. |

## 3. Session and queue rules

Session status: `scheduled` → `in_progress` → `completed`.

Appointment status used by the queue: `booked` → `arrived` (optional) →
`in_consultation` → `completed` or `no_show`. `cancelled` is set by the booking
side (BR-07 is not built yet).

- **Start session:** only from `scheduled`.
- **Call next:** only while `in_progress`, and only when the previous patient is
  no longer `in_consultation`. Picks the lowest-numbered waiting patient: every
  `arrived` patient (including one who arrived late, below the current number),
  plus `booked` patients above the current number. A patient is never called
  twice. If nobody is waiting, it returns `409 No patient is waiting to be called`.
  A booked patient below the current number who never arrives is not called; the
  doctor can review them when the session ends.
- **Complete / no-show:** only for the patient who is `in_consultation` and whose
  number is the session's current number. Any other patient gets `409`.
- **Mark arrived:** only for a `booked` appointment, while the session is
  `scheduled` or `in_progress`.
- **End session:** only from `in_progress`, and not while a patient is in
  consultation. Patients still `booked` or `arrived` are left unchanged for
  review. The system does not mark them automatically.

Every queue action locks the session row, so two clients acting on the same
session run one after another.

## 4. Consultation notes and chat (DR-04)

- A consultation record starts when the doctor calls a patient and ends when the
  doctor completes or marks no-show.
- Notes: diagnosis, advice and prescription, up to 4000 characters each. Saving
  replaces all three; a blank field clears it. Each save is also appended to
  `consultation_note_revisions`, which is append-only (a database trigger refuses
  updates and deletes). The panel shows earlier versions. Stored as AES-256-GCM ciphertext (envelope `v2`) bound to its row and field, so a value moved to another field fails to decrypt;
  with the key in `MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY`.
- Chat: online sessions only. Sending is allowed only while the patient is
  `in_consultation`. Messages are up to 1000 characters and encrypted at rest.
  History returns the newest 100 messages, oldest first.
- Not built: realtime push (STOMP), the patient side of notes and chat (CT-07/08),
  and any reading of notes or chat by MANAGER or ADMIN (they are denied).

## 5. API reference (all under `/api/v1/doctor`, role DOCTOR)

| Method | Path | Purpose |
|---|---|---|
| GET | `/sessions?page&size` | The doctor's sessions, ordered by date and start time. Size is 1 to 50. |
| GET | `/sessions/{id}/appointments?page&size` | Appointments in one of the doctor's sessions. |
| POST | `/sessions/{id}/start` | Start a scheduled session. |
| POST | `/sessions/{id}/call-next` | Call the next waiting patient. |
| POST | `/sessions/{id}/end` | End an in-progress session. |
| POST | `/sessions/{id}/appointments/{aid}/arrive` | Mark a booked patient arrived. |
| POST | `/sessions/{id}/appointments/{aid}/complete` | Complete the patient in consultation. |
| POST | `/sessions/{id}/appointments/{aid}/no-show` | Mark the patient in consultation as no-show. |
| GET | `/sessions/{id}/appointments/{aid}/consultation` | Read notes (decrypted for the doctor). |
| PUT | `/sessions/{id}/appointments/{aid}/consultation` | Replace notes. Every save is also kept in the history. |
| GET | `/sessions/{id}/appointments/{aid}/consultation/history` | Earlier and current versions, newest first (up to 50). |
| GET | `/sessions/{id}/appointments/{aid}/messages` | Read chat history (online sessions). |
| POST | `/sessions/{id}/appointments/{aid}/messages` | Send a chat message. |

Errors: `404` for another doctor's session or an appointment outside the
session, `409` for a rule violation, `400` for invalid input. Error messages do
not contain stack traces or clinical text.

The frontend reaches these paths only through the BFF proxy at
`/api/v1/...`, which allows only the methods and paths listed above.

## 6. Limitations

- **Patient identity:** patient names are stored encrypted and there is no
  approved decryption path for doctors. Lists show booking reference and number
  only.
- **Realtime:** queue and chat updates use polling, not WebSocket/STOMP. The
  websocket starter is in the backend POM, but no STOMP handler exists yet.
- **Approvals:** TL-01, TL-03 and TL-05 are not recorded as approved in the
  repository. Schema change V8 (arrived and in-consultation statuses) was added
  on the local `doctor` branch to support the queue. It needs team review before
  it is shared or pushed.
- **Cancellation (BR-07):** not built. Cancelled appointments are only produced by
  test data.
- **Dashboard counts:** based on the first 50 sessions.

## 7. Verification evidence

Commands run on branch `doctor`, with the backend test database
`medichannel_booking_test` (an existing disposable database). Results are from
the last full run, which the commit history reflects.

| Check | Command | Result |
|---|---|---|
| Backend, all tests | `./mvnw test` in `backend/` | 200 tests, 0 failures, 0 errors |
| Frontend types | `npx tsc --noEmit` in `frontend/` | Passes |
| Frontend lint | `npm run lint` | Passes |
| Frontend tests | `npx vitest run` | 78 tests pass |
| Frontend build | `npx next build` | Passes |

Doctor-specific tests:

- `DoctorQueueServiceTest` (10): transition table, ownership, consultation rows, late arrival.
- `DoctorQueueConcurrencyTest` (1): five simultaneous call-next calls on PostgreSQL;
  exactly one succeeds.
- `DoctorConsultationServiceTest` (7): notes round trip, ciphertext at rest, a note moved to another field fails,
  other doctors denied, chat only for online sessions and during consultation.
- `ClinicalEncryptionServiceTest` (5): round trip, wrong key, tampering, key size.
- `AppointmentBookingServiceTest` (12): includes arrived and in-consultation
  counting as active (V8).
- `DoctorScheduleControllerAuthorizationTest` (7): customer, manager and admin
  denied on queue and clinical endpoints.
- `DoctorDemoFixtureTest` (1): demo fixture loads with foreign keys intact and
  call-next works on it; rolled back.
- `doctor-route.test.ts` (6): BFF allows only the named queue, consultation and
  message paths.

Timezone boundaries are covered by `AppointmentBookingServiceTest` (cutoffs in
Asia/Colombo) and by `doctor-dashboard.test.ts` (clinic date).

## 8. Demo data

`backend/src/test/resources/fixtures/doctor-demo.sql` holds one fictional
doctor, one online session in progress, and three appointments. It is loaded
only by tests, inside a rolled-back transaction. Do not load it into a
development database used by others.
