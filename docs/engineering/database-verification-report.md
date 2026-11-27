# MediChannel Database Schema Verification Report

**Review date:** 27 November 2026
**Scope:** Read-only verification; no database or application data was changed. The user selected the populated `docs/assignment/assignment-specification.md` as the assignment authority and its Section 15 deployment target over DEP-002 and the DOCX; see `decision-log.md`.

## 1. Executive summary

The local PostgreSQL listener responded to a readiness probe, but a read-only `psql` catalog query against the specified local database did not establish a session. No database credentials were supplied or retried. Consequently, the live server version, schemas, tables, columns, constraints, indexes, defaults, and Flyway history could not be independently inspected. No claims below about the *actual* database structure should be inferred from the source schema.

The developer-provided state says PostgreSQL 18.6, database `medichannel_dev`, and successful Flyway V1/V2 entries. These statements are recorded as supplied, not independently verified.

Source review found:

- V1 defines `crud_test_records`; V2 defines 14 MediChannel domain tables and 11 explicit indexes.
- Normalized DDL in V2 and `database/schema.sql` is equivalent. The standalone schema has transaction markers and omits V1's CRUD-test table.
- Only `crud_test_records` is mapped by a JPA entity/repository.
- Several source-level mismatches with the assignment affect role names, online sessions, booking integrity, lifecycle statuses, encryption assurance, and historical retention.

**Verification outcome:** actual-database comparison is **blocked pending authorized read-only access**. No migration, SQL write, backend startup, or application-source change was performed.

## 2. Actual database structure

### Connection and evidence

| Check | Result |
|---|---|
| Local PostgreSQL readiness probe | Listener accepted a readiness probe on the configured local port. |
| Read-only catalog session | Not established using the available local connection context. Error details were suppressed to avoid exposing connection identities. |
| Database/version | Developer-supplied as `medichannel_dev` / PostgreSQL 18.6; not independently confirmed. |
| Flyway history | Developer-supplied V1 and V2 `SUCCESS`; not independently queried. |
| Actual schemas, tables, columns, types, keys, constraints, indexes, nullability, defaults | **Not verified.** |

No source-to-live diff can truthfully identify missing or unexpected database objects until catalog access succeeds. The listener response alone does not establish that the specified database exists or that the local credentials are authorized.

### Source-defined expected structure (not observed live)

The two Flyway migrations would define 15 tables in total if both had been successfully applied to the inspected database:

| Table | Source-defined key structure and notable fields |
|---|---|
| `crud_test_records` | Identity `BIGINT` primary key; required `name VARCHAR(100)`; nullable `description VARCHAR(255)`; `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`. |
| `users` | Identity `BIGINT` PK; ciphertext/HMAC email, password hash, role, account flags, failed-login count, created/updated timestamps; unique email HMAC; role and nonnegative-failure checks. |
| `patients` | Identity PK; unique required `user_id` FK; ciphertext personal fields and optional unique NIC HMAC. |
| `specialisations` | Identity PK; required unique name; optional description; active flag default true. |
| `doctors` | Identity PK; unique required user FK, required specialisation FK, display name, unique SLMC number, fee `NUMERIC(12,2)` default zero, profile fields and active flag. |
| `rooms` | Identity PK; required unique room number; optional location; active flag default true. |
| `sessions` | Identity PK; required doctor and room FKs, date/time range, session type, capacity and slot duration, fee, delay and appointment counters, status. Room is `NOT NULL` in source. |
| `appointments` | Identity PK; required patient/session FKs, positive appointment number, unique booking reference, optional visit-reason ciphertext, status/payment status and booking/cancellation timestamps; unique `(session_id, appointment_number)`. |
| `consultations` | Identity PK; unique required appointment FK; diagnosis/advice/prescription ciphertext fields and start/end timestamps. |
| `chat_messages` | Identity PK; required appointment and sender FKs, message ciphertext, sent timestamp and read flag. |
| `payments` | Identity PK; unique required appointment FK, `NUMERIC(12,2)` amount, method/status, paid timestamp and optional recorder FK. |
| `notifications` | Identity PK; required user FK, type, message, read flag and created timestamp. |
| `feedback` | Identity PK; unique appointment FK, doctor FK, rating, comment, status and timestamp. |
| `notices` | Identity PK; optional creator FK, required title/content, publication flag/timestamp and created timestamp. |
| `audit_logs` | Identity PK; optional user FK, action/entity details, optional `INET` IP address and created timestamp. |

Every listed table declares an identity `BIGINT` primary key. Source `NOT NULL`, defaults, FK actions, unique constraints and CHECK expressions are defined in [V1](../../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql), [V2](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql), and [schema.sql](../../database/schema.sql). They are not confirmed as present in the database.

The 11 explicitly declared V2 indexes are:

`idx_doctors_specialisation_active`, `idx_sessions_doctor_date_status`, `idx_sessions_room_date`, `idx_appointments_patient_booked`, `idx_appointments_session_status`, `idx_chat_messages_appointment_sent`, `idx_notifications_user_unread`, `idx_feedback_doctor_status`, `idx_notices_published_date`, `idx_audit_logs_user_created`, and `idx_audit_logs_entity`.

Primary-key and unique constraints also imply indexes in PostgreSQL; those are separate from the 11 explicit `CREATE INDEX` statements.

## 3. Schema versus migration comparison

| Comparison | Finding |
|---|---|
| `database/schema.sql` vs V2 | Equivalent DDL after ignoring comments, whitespace, and `BEGIN`/`COMMIT` markers. Both define the same 14 domain tables and 11 explicit indexes. |
| V1 vs standalone schema | V1 creates `crud_test_records`; the standalone `schema.sql` does not. Therefore `schema.sql` alone does not represent the complete table set expected after V1 + V2. |
| Flyway source inventory | V1 creates one CRUD table; V2 creates 14 domain tables and 11 explicit indexes. No additional migration SQL files were found. |
| Flyway history vs actual objects | **Unverified.** The reported successful V1/V2 history was not queried, and successful history entries alone do not prove that the current schema has not drifted since migration. |
| JPA mappings | Only `CrudTestRecord` maps to `crud_test_records`; only `CrudTestRepository` was found. Domain tables have no JPA entity/repository mapping in the inspected source. |
| Runtime schema validation | The available JPA mapping cannot establish that all 14 domain tables and their constraints match the migrations. |

References: [V1 migration](../../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql), [V2 migration](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql), [standalone schema](../../database/schema.sql), [CrudTestRecord](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java), and [CrudTestRepository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java).

## 4. Assignment requirement compliance matrix

“Schema evidence” below describes checked-in SQL only. A column or constraint does not prove that business behavior, encryption, or authorization is implemented.

| Requirement | Source-schema evidence | Assessment |
|---|---|---|
| Roles `ADMIN`, `CUSTOMER`, `DOCTOR`, `MANAGER` | `users_role_check` allows lowercase `admin`, `patient`, `doctor`, `staff`. | **Mismatch.** Does not match the assignment role vocabulary. |
| Doctor sessions and session types | `sessions` has `doctor_id`, date/time, `session_type`, capacity, slot duration, fee and status. | **Partial.** `session_type` has no allowed-value check; bounds are only positive, not the required capacity 1–60 and duration 5–30. |
| Physical and online sessions | `sessions.room_id` is required for every row; `session_type` is a free-form string. | **Mismatch/partial.** Online sessions cannot omit a room under this schema; no source constraint distinguishes the two types. |
| Session statuses and overlap | Session check permits `scheduled`, `in_progress`, `completed`, `cancelled`; doctor/room FKs exist. | **Incomplete.** Required `OPEN` is absent; no overlap constraint or service logic is established by these SQL files. |
| Appointment numbering/capacity | Positive number, unique `(session_id, appointment_number)`, and session counters are present. | **Partial.** No database rule ties a booking number to `max_patients`; no allocator, concurrency protection, or never-reuse behavior is established. |
| One active appointment per patient/session | Patient and session FKs exist. | **Missing in schema.** No partial unique constraint for active bookings; service enforcement is not demonstrated by the schema. |
| Appointment lifecycle | Check allows `booked`, `confirmed`, `cancelled`, `completed`, `no_show`. | **Mismatch.** Required `ARRIVED` and `IN_CONSULTATION` are absent; `confirmed` is not in the specified lifecycle. |
| Payments | `payments` table has amount `NUMERIC(12,2)`, status/method fields and a unique appointment FK; appointment also has payment status. | **Present in schema, behavior unverified.** Unique appointment FK permits at most one payment record per appointment; confirm this meets the payment/refund/partial-payment requirements. |
| Medical records | `consultations` contains diagnosis, advice and prescription ciphertext-named fields linked to an appointment. | **Partial schema only.** No separate medical-history table is defined; no clinical access policy or record behavior is established. |
| Encrypted personal/medical fields | Ciphertext-named text fields exist for email, patient details, visit reason, consultation fields and chat messages; email/NIC HMAC columns exist. | **Not verified as encryption.** SQL types/names do not implement AES-256-GCM, per-value random IVs, HMAC-SHA256, or key handling. No cryptographic implementation was found in the inspected JPA/repository layer. |
| Chat messages | `chat_messages` stores a ciphertext-named message and sender/appointment FKs. | **Partial schema only.** No 1000-character validation, room lifecycle, privacy/authorization, or WebSocket behavior is proven. |
| Notifications | `notifications` has user, type, message, read flag and timestamp. | **Partial schema only.** No delivery behavior is established; `message` is plain `TEXT` in the schema. |
| Feedback | `feedback` has appointment/doctor FKs, rating check 1–5, comment and status. | **Partial schema only.** No submit/moderation behavior is established. Its appointment FK cascades on delete. |
| Audit logs | `audit_logs` records user/action/entity/IP/time fields. | **Partial schema only.** No append-only enforcement or audit events are established. User deletion sets the FK to null. |
| Historical retention | Several FKs use `ON DELETE RESTRICT` or `SET NULL`; others use `CASCADE`. | **Mismatch/risk.** Cascades from users to patients/doctors, appointments to chat/feedback, and users to notifications can remove related history. No general status-only retention policy is encoded. |
| Required keys, constraints, indexes | Source declares PK/FK/UNIQUE/NOT NULL/CHECK constraints and 11 explicit indexes. | **Present in source; live presence unverified.** |

The assignment baseline is the user-selected [Markdown specification](../assignment/assignment-specification.md), particularly its business rules, privacy, encryption, and database sections. The engineering interpretation is also recorded in [requirements-traceability.md](./requirements-traceability.md).

## 5. Critical problems

1. **Live schema verification is blocked.** No actual object inventory or Flyway history was obtained. It is not possible to confirm missing/unexpected tables, column/type drift, constraint/index gaps, or migration-to-database parity.
2. **Historical data can be removed by cascades.** Source FKs include cascade deletes for patient/doctor profiles, chat messages, notifications, and feedback. This conflicts with BR-11's “records with history are never deleted” requirement unless a separately enforced deletion policy prevents those paths. See V2 FK actions.
3. **Schema labels are not evidence of encryption.** Ciphertext-named columns do not prove AES-256-GCM encryption, random IV use, or protection of stored values. The inspected Java entity/repository set contains no domain encryption mapping.

## 6. High-priority problems

1. **Role model mismatch:** source `users_role_check` conflicts with the assignment's four authenticated role names. Source: V2 `users_role_check`.
2. **Session model cannot represent the stated online case cleanly:** `sessions.room_id NOT NULL`; status check omits `OPEN`; capacity/duration checks do not enforce upper/lower assignment ranges; session type is unconstrained. Source: V2 `sessions`.
3. **Booking correctness is not guaranteed by the schema:** no active-booking uniqueness, capacity linkage, overlap protection, or transactional allocator is present. Existing uniqueness on `(session_id, appointment_number)` prevents duplicate pairs but does not guarantee no reuse or safe allocation. Source: V2 `appointments` and `sessions`.
4. **Appointment statuses conflict with required workflow:** `ARRIVED` and `IN_CONSULTATION` are missing from the check constraint. Source: V2 `appointments_status_check`.
5. **Application mapping does not cover domain schema:** only the CRUD demonstration has an entity/repository. The existing JPA mapping cannot validate the domain tables. Source: [entity](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java) and [repository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java).
6. **Database credential fallback is tracked:** [application.properties](../../backend/src/main/resources/application.properties) contains an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment's environment-only secret requirement.

## 7. Medium-priority problems

1. **Standalone schema omits V1's `crud_test_records`.** It is equivalent to V2's domain DDL, not the full Flyway-created structure.
2. **Payment cardinality needs confirmation.** `payments.appointment_id UNIQUE` models at most one payment row per appointment; assess compatibility with partial payments, retries, or refunds.
3. **Schedule timezone policy is not represented in SQL types.** Sessions use separate `DATE` and `TIME` fields; the assignment requires Asia/Colombo interpretation. Application-level timezone behavior remains unverified.
4. **Chat length and privacy are not constrained in schema.** The assignment specifies messages up to 1000 characters and strict patient/treating-doctor access; neither follows from the present columns/FKs.
5. **Deployment configuration only partially matches the selected assignment target.** The user selected Section 15 of the Markdown (Neon/Supabase, API/WebSockets on AWS EC2, frontend on Vercel) over the conflicting DEP-002 row and DOCX (Render/Railway for the API). The existing workflow deploys backend/frontend artifacts to AWS and does not provision PostgreSQL or deploy the frontend to Vercel. This does not identify which database the local instance is; confirm deployment separately before comparing it.

## 8. Recommended correction order

1. Establish an approved **read-only** connection to the intended local database (or an approved snapshot) without sharing credentials in chat. Re-run catalog-only inspection, including schemas, relations, columns/defaults/nullability, constraints, indexes, and Flyway history.
2. Compare the observed catalog with both migration versions and `schema.sql`; record exact drift only after the live catalog is available.
3. Resolve role names, physical/online room semantics, required status values, payment cardinality, and history-retention policy against the assignment before changing schema design.
4. Design reviewed, ordered migrations for approved changes; do not edit V1/V2 in place. Assess existing-data compatibility, rollout, and recovery before any migration execution.
5. Implement and test service-level booking, authorization, privacy, encryption, and retention behavior; do not treat DDL presence as proof of these features.
6. Validate migrations and constraints against a disposable PostgreSQL 18.6 database, including concurrency and lifecycle boundaries, before any approved deployment.

No correction or migration was performed as part of this verification.

## 9. Questions requiring confirmation

1. Can an authorized read-only local connection be made available through the existing database client/profile or a dedicated read-only role? Do not send passwords or connection strings in chat.
2. Is the target definitely the local `medichannel_dev` instance, and is PostgreSQL 18.6 independently confirmed for that instance?
3. Are the developer-reported V1/V2 `SUCCESS` entries from this exact local instance? Can they be confirmed through the approved read-only connection?
4. Should assignment role/status values replace the current lowercase values, or is a compatibility mapping required?
5. Should online sessions have a nullable room, and what exact `session_type` values are approved?
6. Does the payment workflow permit one payment record per appointment, or can it require multiple/partial payment records?
7. Which historical records must survive account/session deletion, and should cascade paths be disallowed?
8. What approved ciphertext/IV storage format is intended for the required AES-256-GCM implementation?
