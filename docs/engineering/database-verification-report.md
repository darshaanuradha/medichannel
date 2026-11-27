# MediChannel Database Schema Verification Report

**Review date:** 27 November 2026
**Scope:** Read-only verification; no database or application data was changed. The user selected the populated `docs/assignment/assignment-specification.md` as the assignment authority and its Section 15 deployment target over DEP-002 and the DOCX; see `decision-log.md`.

## 1. Executive summary

An earlier Copilot-led read-only inspection attempt did not establish a PostgreSQL session. A subsequent **user-performed** read-only connection succeeded, and the user supplied its terminal findings for this report. Copilot did not connect to PostgreSQL, run SQL, or independently inspect that terminal output.

Source review found:

- V1 defines `crud_test_records`; V2 defines 14 MediChannel domain tables and 11 explicit indexes.
- Normalized DDL in V2 and `database/schema.sql` is equivalent. The standalone schema has transaction markers and omits V1's CRUD-test table.
- Only `crud_test_records` is mapped by a JPA entity/repository.
- Several source-level mismatches with the assignment affect role names, online sessions, booking integrity, lifecycle statuses, encryption assurance, and historical retention.

The user-supplied terminal evidence reports PostgreSQL 18.6 on `medichannel_dev`, successful V1/V2 Flyway history, and this complete `public` table inventory: 15 application tables plus `flyway_schema_history`, for 16 total. It also reports a 10-column `public.users`, the legacy lowercase role constraint, no user rows, and no `locked_until` column.

**Verification outcome:** live-database facts below are attributed to the user-provided terminal evidence, not independent Copilot verification. Source review is independently established; a complete catalog-to-source comparison remains incomplete. This update does not approve or implement V3 changes. The authentication contract remains **APPROVED WITH CONDITIONS**: do not map/migrate roles before inspecting actual rows and Flyway history (the supplied evidence documents that inspection for this local database, but does not authorize a migration); first ADMIN creation must use a secure one-time server-side bootstrap with no hardcoded/default password; and the cookie-authenticated WebSocket handshake remains provisional pending assignment-wording and routing-compatibility verification.

## 2. Actual database structure

### Connection and evidence

| Check | Result |
|---|---|
| Earlier Copilot-led attempt | A readiness probe received a response, but the subsequent read-only catalog session was not established. This was a blocked attempt, not a successful database inspection. |
| Subsequent user-performed session | User reports a successful PostgreSQL 18.6 connection to `medichannel_dev` and supplied terminal findings. Copilot did not establish this connection or run the commands. |
| Flyway history | User reports successful history records for V1 and V2. |
| `public` table count | User supplies the complete list below: 15 application tables and one Flyway metadata table, 16 total. |
| `public.users` | User reports 10 columns, a primary key, unique `email_hmac`, a role CHECK allowing `admin`, `patient`, `doctor`, `staff`, and a non-negative failed-login CHECK. `\d+ public.users` reportedly confirmed the live table definition and foreign-key references. |
| User-role distribution | User reports the query returned zero rows. |
| Lock expiry | User reports no `locked_until` column. |
| Copilot database access | None. These live facts are transcribed from user-provided terminal evidence and were not independently queried. |

### Complete user-supplied live table inventory

```text
appointments
audit_logs
chat_messages
consultations
crud_test_records
doctors
feedback
flyway_schema_history
notices
notifications
patients
payments
rooms
sessions
specialisations
users
```

### Table inventory reconciliation

“Verified match” here means the table name appears in both source and the user-supplied live inventory; it does **not** establish structural equality.

| Table | V1 | V2 | `database/schema.sql` | User-supplied live catalog | Inventory result |
|---|---:|---:|---:|---:|---|
| `crud_test_records` | Yes | No | No | Yes | **Verified match** with V1; intentionally absent from the standalone domain schema. Structure is not verified live. |
| `users` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `patients` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `specialisations` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `doctors` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `rooms` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `sessions` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `appointments` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `consultations` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `chat_messages` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `payments` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `notifications` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `feedback` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `notices` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `audit_logs` | No | Yes | Yes | Yes | **Verified match** for table name. |
| `flyway_schema_history` | No | No | No | Yes | **Live-only** relative to application migration/schema DDL; expected Flyway metadata, not an unexpected application table. |

**Inventory result:** all 15 source-defined application table names appear in the supplied live inventory. No source-defined application table is absent, and no live-only application table is reported. `flyway_schema_history` is the one additional live relation. V1/V2 create 15 application tables; Flyway maintains its metadata table separately.

## 3. Schema versus migration comparison

### Migration sequence and source-to-source comparison

| Source | Version/description | Application tables created |
|---|---|---|
| [V1__create_crud_test_records.sql](../../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql) | V1 — `create crud test records` | `crud_test_records` |
| [V2__create_medichannel_schema.sql](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql) | V2 — `create medichannel schema` | 14 domain tables listed above |

The user reports that live Flyway history records both V1 and V2 as successful. Copilot did not query `flyway_schema_history`. The V2 DDL and [`database/schema.sql`](../../database/schema.sql) agree for all 14 domain tables and 11 explicit indexes after disregarding comments and the standalone file’s `BEGIN`/`COMMIT` wrapper. `schema.sql` does not include V1’s CRUD table, so it is a standalone domain schema rather than the union of all application migration DDL. This is a **Verified difference between source inventories**, not evidence of a live missing table: `crud_test_records` is present in V1 and the supplied live inventory.

### Structural comparison by application table

The source definitions below come from V1/V2; V2 and `schema.sql` agree as described above. `NN` means `NOT NULL`; omitted nullable columns have no `NOT NULL` declaration. Identity primary keys are shown explicitly. A **Source-only** structural definition means the SQL defines it but the supplied live evidence does not establish that detail. Live table-name presence is covered by the inventory above.

| Table | Source columns, types, nullability and defaults | Source keys, foreign keys, checks and explicit indexes | Live structural finding |
|---|---|---|---|
| `crud_test_records` | `id BIGINT IDENTITY PK`; `name VARCHAR(100) NN`; `description VARCHAR(255)`; `created_at TIMESTAMP NN DEFAULT CURRENT_TIMESTAMP`. | No other unique/FK/CHECK constraints or explicit indexes. | Table name **Verified match**. Remaining structure **Source-only**; no live column definition supplied (**Not verified**). |
| `users` | `id BIGINT IDENTITY PK`; `email_ciphertext TEXT NN`; `email_hmac VARCHAR(128) NN`; `password_hash TEXT NN`; `role VARCHAR(30) NN`; `active BOOLEAN NN DEFAULT TRUE`; `locked BOOLEAN NN DEFAULT FALSE`; `failed_login_attempts INTEGER NN DEFAULT 0`; `created_at`, `updated_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`. | `email_hmac` UNIQUE; `users_role_check` allows `admin`, `patient`, `doctor`, `staff`; `users_failed_login_check` requires count `>= 0`. No explicit V2 index. Source has no `locked_until`. | **Verified match** for the user-reported 10-column definition, primary key, unique email HMAC, role/failure checks, and absence of `locked_until`, to the extent those details are enumerated in the supplied terminal summary. The supplied `\d+` also reports FK references, but their names/actions and indexes are **Not verified** from the summary. |
| `patients` | `id BIGINT IDENTITY PK`; `user_id BIGINT NN`; `full_name_ciphertext TEXT NN`; nullable `nic_ciphertext TEXT`, `nic_hmac VARCHAR(128)`, `phone_ciphertext TEXT`, `address_ciphertext TEXT`, `date_of_birth_ciphertext TEXT`, `gender_ciphertext TEXT`. | `user_id` UNIQUE; `patients_user_fk` → `users(id) ON DELETE CASCADE`; `nic_hmac` UNIQUE when non-NULL. No CHECK or explicit index. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `specialisations` | `id BIGINT IDENTITY PK`; `name VARCHAR(150) NN`; nullable `description TEXT`; `active BOOLEAN NN DEFAULT TRUE`. | `name` UNIQUE. No FK/CHECK or explicit index. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `doctors` | `id BIGINT IDENTITY PK`; `user_id BIGINT NN`; `specialisation_id BIGINT NN`; `display_name VARCHAR(200) NN`; `slmc_number VARCHAR(80) NN`; nullable `qualifications TEXT`, `bio TEXT`; `consultation_fee NUMERIC(12,2) NN DEFAULT 0`; `active BOOLEAN NN DEFAULT TRUE`. | `user_id` and `slmc_number` UNIQUE; user FK `ON DELETE CASCADE`; specialisation FK `ON DELETE RESTRICT`; fee `>= 0`; explicit index `idx_doctors_specialisation_active(specialisation_id, active)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `rooms` | `id BIGINT IDENTITY PK`; `room_number VARCHAR(50) NN`; nullable `location VARCHAR(255)`; `active BOOLEAN NN DEFAULT TRUE`. | `room_number` UNIQUE. No FK/CHECK or explicit index. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `sessions` | `id BIGINT IDENTITY PK`; `doctor_id`, `room_id BIGINT NN`; `session_date DATE NN`; `start_time`, `end_time TIME NN`; `session_type VARCHAR(50) NN`; `max_patients`, `minutes_per_patient INTEGER NN`; `fee NUMERIC(12,2) NN DEFAULT 0`; `delay_minutes INTEGER NN DEFAULT 0`; `next_appointment_number INTEGER NN DEFAULT 1`; `current_appointment_number INTEGER NN DEFAULT 0`; `status VARCHAR(30) NN DEFAULT 'scheduled'`. | Doctor and room FKs `ON DELETE RESTRICT`; checks for end after start, positive capacity/duration, nonnegative fee/delay, counter bounds, and status in `scheduled/in_progress/completed/cancelled`. Explicit indexes `idx_sessions_doctor_date_status(doctor_id, session_date, status)` and `idx_sessions_room_date(room_id, session_date)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `appointments` | `id BIGINT IDENTITY PK`; `patient_id`, `session_id`, `appointment_number INTEGER NN`; `booking_reference VARCHAR(100) NN UNIQUE`; nullable `reason_ciphertext TEXT`; `status VARCHAR(30) NN DEFAULT 'booked'`; `payment_status VARCHAR(30) NN DEFAULT 'pending'`; `booked_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`; nullable `cancelled_at TIMESTAMPTZ`. | Patient/session FKs `ON DELETE RESTRICT`; UNIQUE `(session_id, appointment_number)`; number `> 0`; status check `booked/confirmed/cancelled/completed/no_show`; payment status check `pending/paid/partially_paid/refunded/failed`. Explicit indexes `idx_appointments_patient_booked(patient_id, booked_at DESC)` and `idx_appointments_session_status(session_id, status)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `consultations` | `id BIGINT IDENTITY PK`; `appointment_id BIGINT NN UNIQUE`; nullable diagnosis/advice/prescription `TEXT`; nullable `started_at`, `ended_at TIMESTAMPTZ`. | Appointment FK `ON DELETE RESTRICT`; CHECK permits null times or requires `ended_at >= started_at`. No explicit index. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `chat_messages` | `id BIGINT IDENTITY PK`; `appointment_id`, `sender_user_id BIGINT NN`; `message_ciphertext TEXT NN`; `sent_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`; `read_status BOOLEAN NN DEFAULT FALSE`. | Appointment FK `ON DELETE CASCADE`; sender FK to `users(id) ON DELETE RESTRICT`; explicit index `idx_chat_messages_appointment_sent(appointment_id, sent_at)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `payments` | `id BIGINT IDENTITY PK`; `appointment_id BIGINT NN UNIQUE`; `amount NUMERIC(12,2) NN`; `payment_method VARCHAR(40) NN`; `payment_status VARCHAR(30) NN DEFAULT 'pending'`; nullable `paid_at TIMESTAMPTZ`, `recorded_by BIGINT`. | Appointment FK `ON DELETE RESTRICT`; recorder FK to `users(id) ON DELETE SET NULL`; amount `>= 0`; status check `pending/paid/failed/refunded/cancelled`. No explicit index. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `notifications` | `id BIGINT IDENTITY PK`; `user_id BIGINT NN`; `notification_type VARCHAR(80) NN`; `message TEXT NN`; `is_read BOOLEAN NN DEFAULT FALSE`; `created_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`. | User FK `ON DELETE CASCADE`; explicit index `idx_notifications_user_unread(user_id, is_read, created_at DESC)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `feedback` | `id BIGINT IDENTITY PK`; `appointment_id`, `doctor_id`, `rating INTEGER NN`; nullable `comment TEXT`; `status VARCHAR(30) NN DEFAULT 'pending'`; `created_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`. | Appointment UNIQUE and FK `ON DELETE CASCADE`; doctor FK `ON DELETE RESTRICT`; rating 1–5; status `pending/approved/rejected/hidden`; explicit index `idx_feedback_doctor_status(doctor_id, status, created_at DESC)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `notices` | `id BIGINT IDENTITY PK`; nullable `created_by BIGINT`; `title VARCHAR(255) NN`; `content TEXT NN`; `published BOOLEAN NN DEFAULT FALSE`; nullable `published_at TIMESTAMPTZ`; `created_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`. | Creator FK to `users(id) ON DELETE SET NULL`; explicit index `idx_notices_published_date(published, published_at DESC)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |
| `audit_logs` | `id BIGINT IDENTITY PK`; nullable `user_id BIGINT`; `action VARCHAR(100) NN`; nullable `entity_type VARCHAR(100)`, `entity_id BIGINT`, `ip_address INET`; `created_at TIMESTAMPTZ NN DEFAULT CURRENT_TIMESTAMP`. | User FK `ON DELETE SET NULL`; explicit indexes `idx_audit_logs_user_created(user_id, created_at DESC)` and `idx_audit_logs_entity(entity_type, entity_id)`. | Table name **Verified match**; definitions are **Source-only**; live structural equality **Not verified**. |

For every V2 row except the summarized `users` details, the supplied live evidence confirms table-name presence only. It does not provide live column definitions, nullability/defaults, identity details, PK/UNIQUE/CHECK definitions, FK targets/actions, or explicit indexes. Even for `users`, the summary does not provide the full FK and index definitions. Therefore, equality of all 15 application table structures is **Not verified**.

### Findings using the required evidence labels

- **Verified match:** all 15 application table names in V1/V2 appear in the supplied live inventory. The reported `users` columns and named constraints align with V2's source definition.
- **Verified difference:** `database/schema.sql` omits `crud_test_records`, which V1 creates and the live inventory includes. This is a difference between the standalone schema and the full migration set; it is not a live missing table.
- **Live-only:** `flyway_schema_history` appears in the supplied live inventory but not in application migration DDL or `schema.sql`; it is Flyway metadata.
- **Source-only:** detailed V1/V2 definitions for tables other than the reported `users` details. Their table names are live, but their live structures were not supplied.
- **Not verified:** complete structural equality across the 15 application tables, including all columns/types, nullability/defaults, PK/UNIQUE/CHECK constraints, FK actions, and indexes.
- **Verified difference from the approved role vocabulary:** the reported live/source `users_role_check` allows lowercase legacy values, not the approved canonical role names. The reported zero-row result means there were no local user values to map at the time of that query; it does not authorize changing the constraint or establish the state of other environments.

References: [V1 migration](../../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql), [V2 migration](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql), [standalone schema](../../database/schema.sql), [CrudTestRecord](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java), and [CrudTestRepository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java).

## 4. Assignment requirement compliance matrix

“Schema evidence” below describes checked-in SQL only. A column or constraint does not prove that business behavior, encryption, or authorization is implemented.

| Requirement | Source-schema evidence | Assessment |
|---|---|---|
| Roles `ADMIN`, `CUSTOMER`, `DOCTOR`, `MANAGER` | Source and user-reported live `users_role_check` allow lowercase `admin`, `patient`, `doctor`, `staff`; the user reports zero user rows. | **Mismatch.** No existing local rows were reported for mapping, but the constraint still conflicts with the approved canonical roles. No mapping or migration is approved by this report. Other environments remain unverified. |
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

1. **Full live-schema comparison remains incomplete.** The user supplied successful V1/V2 history, the complete table-name inventory, and `users` details, but not per-table catalog definitions. Copilot did not connect to PostgreSQL; full column/type/constraint/index drift cannot be determined from the supplied summary.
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

## 8. Implications for future V3 planning

These are migration-planning implications only; **no V3 change is approved or implemented here**. The approved authentication contract and all three mandatory conditions remain in force.

- **Role constraint:** the supplied local query reported zero user rows, so there were no local role values to map at that time. The existing constraint still permits only legacy lowercase values and conflicts with the approved canonical roles. A future migration may need to replace that constraint, but changing it requires separate approval and does not authorize assuming mappings in other environments. The user's V1/V2 history evidence satisfies the inspection precondition for this reported local database only; it is not migration approval.
- **Timed lockout:** `locked` and `failed_login_attempts` exist, but the live `users` evidence reports no `locked_until`. A durable 15-minute lock expiry therefore remains a potential schema requirement; exact counter-reset/concurrency behavior is unresolved.
- **Temporary staff passwords:** `active` supports account activation/deactivation, and `password_hash` supports storing a hash. The source/live `users` definition has no reported forced-password-change state. A persistent marker may be needed to enforce the required first-login password change.
- **Logout revocation:** the supplied 16-table list has no dedicated token-revocation table. Server-side logout revocation is approved in the authentication contract, but its persistence mechanism is unresolved; a revocation table is only a candidate, not an approved V3 design.
- **Existing fields:** `email_hmac` already has a unique constraint, so do not propose a duplicate uniqueness index without new evidence. `audit_logs` exists in the live inventory and source, but its full live definition and append-only enforcement were not supplied. No extra audit table is established as necessary.
- **Application behavior:** BCrypt, bootstrap, authentication/authorization, HMAC calculation, cookie/CSRF handling, and audit event writing require application behavior; table presence alone does not provide them. First ADMIN must use a secure one-time server-side bootstrap with no hardcoded/default password. Cookie-authenticated WebSocket handshake remains provisional pending assignment and routing verification.

Any future V3 proposal must remain forward-only, account for this reported database's V1/V2 success history, reconcile `schema.sql`, include a data-impact/rollout/recovery review, and receive separate user approval before implementation or execution.

## 9. Recommended correction order

1. Obtain user-performed read-only catalog definitions for each of the 15 application tables and `flyway_schema_history`, covering columns/types/defaults/nullability, keys, constraints, FK actions, and indexes. Reconcile those definitions with the supplied V1/V2 history and source SQL. Do not claim Copilot independently verified them.
2. Resolve role names, physical/online room semantics, required status values, payment cardinality, and history-retention policy against the assignment before proposing schema changes.
3. Design reviewed, ordered migrations only for subsequently approved changes; do not edit V1/V2 in place. Assess existing-data compatibility, rollout, and recovery before any migration execution.
4. Implement and test service-level booking, authorization, privacy, encryption, and retention behavior; do not treat DDL presence as proof of these features.
5. Validate any later approved migrations and constraints against a disposable PostgreSQL 18.6 database, including concurrency and lifecycle boundaries, before deployment.

No correction or migration was performed as part of this verification.

## 10. Questions requiring confirmation

1. Can user-performed catalog definitions for all 16 listed tables be supplied for documentation reconciliation? Do not send credentials or connection strings.
2. Are other environments in scope, and have their user records and Flyway histories been inspected before any role mapping is proposed?
3. Should canonical assignment roles replace the lowercase role constraint in a future, separately approved migration? The reported local role distribution is empty, but no migration is authorized here.
4. Should online sessions have a nullable room, and what exact `session_type` values are approved?
5. Does the payment workflow permit one payment record per appointment, or can it require multiple/partial payment records?
6. Which historical records must survive account/session deletion, and should cascade paths be disallowed?
7. What approved ciphertext/IV storage format is intended for the required AES-256-GCM implementation?
