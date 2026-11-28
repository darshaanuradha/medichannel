# MediChannel Database Schema Verification Report

**Review date:** 28 November 2026
**Scope:** Read-only verification; no database or application data was changed. The user selected the populated `docs/assignment/assignment-specification.md` as the assignment authority and its Section 15 deployment target over DEP-002 and the DOCX; see `decision-log.md`.

## 1. Executive summary

An earlier Copilot-led read-only inspection attempt did not establish a PostgreSQL session. A subsequent **user-performed** read-only connection succeeded, and the user supplied its terminal findings for this report. Copilot did not connect to PostgreSQL, run SQL, or independently inspect that terminal output.

Source review and comparison against the user-supplied PostgreSQL 18.6 schema-only dump found:

- V1 defines `crud_test_records`; V2 defines 14 MediChannel domain tables and 11 explicit indexes.
- Normalized DDL in V2 and `database/schema.sql` is equivalent. The standalone schema has transaction markers and omits V1's CRUD-test table.
- All 15 application-table definitions in the dump match their V1/V2 definitions, including columns, types, nullability, defaults, identity properties, keys, constraints, foreign-key actions, and explicit indexes.
- The dump contains one additional, expected Flyway metadata table, `flyway_schema_history`; it is not application schema.
- `crud_test_records` and `users` are mapped by JPA entities/repositories; other domain tables remain unmapped.
- Several source-level mismatches with the assignment affect role names, online sessions, booking integrity, lifecycle statuses, encryption assurance, and historical retention.

The user reports that the supplied schema-only dump was produced from `medichannel_dev` using PostgreSQL/pg_dump 18.6. Copilot inspected the dump file itself (not the database connection). It contains 15 application tables plus `flyway_schema_history`, 16 tables total. The dump confirms the 10-column `users` definition, legacy lowercase role constraint, and absence of `locked_until`. Earlier user terminal evidence reports successful V1/V2 Flyway history and zero user rows.

V3 (canonical role constraint), V4 (`locked_until TIMESTAMPTZ NULL`), and V5 (server-side JWT revocation records) have since been created but **none has been applied**. The current entity mappings expect `locked_until` and `revoked_tokens`; the supplied dump predates those changes and does not establish that either exists in the current database, so database/runtime compatibility remains unverified.

**Verification outcome:** Copilot did not connect to PostgreSQL or independently verify the dump's origin, capture time, data, or Flyway history rows. The supplied dump provides complete structural evidence for a source-to-dump comparison; no application-table structural differences were found. User-reported Flyway success and zero-row findings remain user-provided terminal evidence. V3 and [V4](../../backend/src/main/resources/db/migration/V4__add_user_locked_until.sql) are created but **not applied**; no database update is claimed. V4 is needed for the implemented lockout mapping, and its application/JPA compatibility has not been verified. The authentication contract remains **APPROVED WITH CONDITIONS**: inspect actual target rows and Flyway history before migration execution; first ADMIN creation must use a secure one-time server-side bootstrap with no hardcoded/default password; and the cookie-authenticated WebSocket handshake remains provisional pending assignment-wording and routing-compatibility verification.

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
| Supplied schema-only dump | Copilot read `Desktop/medichannel-public-schema.sql` as a file. The user identifies it as a pg_dump 18.6 schema-only dump from `medichannel_dev`; Copilot did not establish that connection or independently verify the dump's origin. |
| Counts verified directly in dump | 16 tables (15 application + 1 Flyway metadata), 17 FKs, 18 CHECKs, 12 additional UNIQUE constraints excluding PKs, and 12 explicit `CREATE INDEX` statements (11 application + 1 metadata). |
| Copilot database access | None. Live database identity, data rows, and migration history remain user-reported; structural facts below are from direct inspection of the supplied dump file. |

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

### Structural comparison by application table (initial evidence, before dump supplied)

The source definitions below come from V1/V2; V2 and `schema.sql` agree as described above. `NN` means `NOT NULL`; omitted nullable columns have no `NOT NULL` declaration. Identity primary keys are shown explicitly. The live findings in this initial matrix reflect evidence available before the schema-only dump was supplied; the dump-based reconciliation below supersedes its prior **Source-only** and **Not verified** structural labels.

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

At the time this initial matrix was prepared, the supplied live evidence confirmed table-name presence only for most tables. The later schema-only dump provides full structural evidence and is reconciled in the following addendum.

### Findings using the required evidence labels (initial evidence, superseded below)

- **Verified match:** all 15 application table names in V1/V2 appear in the supplied live inventory. The reported `users` columns and named constraints align with V2's source definition.
- **Verified difference:** `database/schema.sql` omits `crud_test_records`, which V1 creates and the live inventory includes. This is a difference between the standalone schema and the full migration set; it is not a live missing table.
- **Live-only:** `flyway_schema_history` appears in the supplied live inventory but not in application migration DDL or `schema.sql`; it is Flyway metadata.
- **Source-only:** detailed V1/V2 definitions for tables other than the reported `users` details. Their table names are live, but their live structures were not supplied.
- **Not verified:** complete structural equality across the 15 application tables, including all columns/types, nullability/defaults, PK/UNIQUE/CHECK constraints, FK actions, and indexes.
- **Verified difference from the approved role vocabulary:** the reported live/source `users_role_check` allows lowercase legacy values, not the approved canonical role names. The reported zero-row result means there were no local user values to map at the time of that query; it does not authorize changing the constraint or establish the state of other environments.

References: [V1 migration](../../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql), [V2 migration](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql), [standalone schema](../../database/schema.sql), [CrudTestRecord](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java), and [CrudTestRepository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java).

### Complete supplied-dump reconciliation

The migration directory contains exactly two SQL files, following `V<version>__<description>.sql`: `V1__create_crud_test_records.sql` and `V2__create_medichannel_schema.sql`. No duplicate or conflicting migration file was found; V2 is the latest source migration. The user reports both versions succeeded in the local database. Because the supplied dump is schema-only, it does not include Flyway history rows; that success status is not independently verified by the dump.

Counts below were checked from the dump's `CREATE TABLE`, `ADD CONSTRAINT`, and `CREATE INDEX` statements. Constraint-backed indexes are not counted as explicit `CREATE INDEX` statements.

| Dump object | Count | Reconciliation |
|---|---:|---|
| Application tables | 15 | All are defined by V1/V2 and present in the dump. |
| Flyway metadata tables | 1 | `flyway_schema_history`; expected metadata, separate from application tables. |
| Primary-key constraints | 16 | One for each application table and one for the Flyway metadata table. |
| Additional UNIQUE constraints (excluding PKs) | 12 | All 12 application constraints match V2; none is declared in V1. |
| Foreign-key constraints | 17 | All 17 match V2, including referenced columns and `ON DELETE` actions. |
| CHECK constraints | 18 | All 18 match V2. |
| Explicit application indexes | 11 | All match V2 and `database/schema.sql`. |
| Explicit Flyway metadata indexes | 1 | `flyway_schema_history_s_idx(success)`, separate from application indexes. |
| Application identity columns | 15 | Each application table has a `BIGINT GENERATED BY DEFAULT AS IDENTITY` primary key; the metadata table does not. |

PostgreSQL renders equivalent source aliases in canonical forms in the dump (for example, `TIMESTAMPTZ` as `timestamp with time zone`, and `VARCHAR(n)` as `character varying(n)`). For every application table, the dump's columns and their types, nullability, defaults, identity definitions, primary key, additional UNIQUE constraints, foreign keys/referenced columns/delete actions, CHECK constraints, and explicit indexes match the applicable migration source. Source FK declarations omit `ON UPDATE`, as does the dump; both therefore use PostgreSQL's default `NO ACTION`.

| Application table | Columns | Additional UNIQUE | FKs | CHECKs | Explicit indexes | Structural result |
|---|---:|---:|---:|---:|---:|---|
| `appointments` | 10 | 2 | 2 | 3 | 2 | **Verified match** |
| `audit_logs` | 7 | 0 | 1 | 0 | 2 | **Verified match** |
| `chat_messages` | 6 | 0 | 2 | 0 | 1 | **Verified match** |
| `consultations` | 8 | 1 | 1 | 1 | 0 | **Verified match** |
| `crud_test_records` | 4 | 0 | 0 | 0 | 0 | **Verified match** with V1; absent from the domain-only `schema.sql` by design. |
| `doctors` | 9 | 2 | 2 | 1 | 1 | **Verified match** |
| `feedback` | 7 | 1 | 2 | 2 | 1 | **Verified match** |
| `notices` | 7 | 0 | 1 | 0 | 1 | **Verified match** |
| `notifications` | 6 | 0 | 1 | 0 | 1 | **Verified match** |
| `patients` | 9 | 2 | 1 | 0 | 0 | **Verified match** |
| `payments` | 7 | 1 | 2 | 2 | 0 | **Verified match** |
| `rooms` | 4 | 1 | 0 | 0 | 0 | **Verified match** |
| `sessions` | 15 | 0 | 2 | 7 | 2 | **Verified match** |
| `specialisations` | 4 | 1 | 0 | 0 | 0 | **Verified match** |
| `users` | 10 | 1 | 0 | 2 | 0 | **Verified match**, including the legacy role CHECK and absence of `locked_until`. |

The counts total 113 application columns, 12 additional UNIQUE constraints, 17 FKs, 18 CHECKs, and 11 explicit application indexes. The unique constraints on `email_hmac` and `nic_hmac` match their source definitions; the dump does not contain a duplicate explicit uniqueness index for either.

#### Flyway metadata table (not an application table)

The dump defines `public.flyway_schema_history` with ten columns: `installed_rank INTEGER NOT NULL`; nullable `version VARCHAR(50)`; `description VARCHAR(200) NOT NULL`; `type VARCHAR(20) NOT NULL`; `script VARCHAR(1000) NOT NULL`; nullable `checksum INTEGER`; `installed_by VARCHAR(100) NOT NULL`; `installed_on TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()`; `execution_time INTEGER NOT NULL`; and `success BOOLEAN NOT NULL`. It has primary key `flyway_schema_history_pk(installed_rank)` and explicit btree index `flyway_schema_history_s_idx(success)`. No other UNIQUE, FK, or CHECK constraint appears in the dump. This is **Live-only** relative to the application migration/schema definitions and is expected Flyway metadata.

#### Current evidence labels and limitations

- **Verified match:** all 15 application tables and their complete structures match V1/V2; the 14 V2 domain tables also match `database/schema.sql`.
- **Verified difference:** `database/schema.sql` omits V1's `crud_test_records`; this is the known difference between the standalone domain schema and the complete migration set, not a live missing table.
- **Live-only:** `flyway_schema_history`, expected Flyway metadata rather than an application table.
- **Source-only:** no application table or structural definition from V1/V2 is absent from the supplied dump.
- **Not verified:** the dump's independent provenance/currentness and its Flyway history row contents. Those require trusted source/capture confirmation or separate user-provided evidence; Copilot did not connect to the database.

No table, column, constraint, FK action, or explicit application-index difference between the supplied dump and the inspected V1/V2 source was found. This is a structural comparison only; the schema-only dump contains no application row data and does not prove runtime business behavior. After this comparison, V3 was created under separate approval to replace only `users_role_check`; it was not applied and does not alter the supplied dump evidence.

## 4. Assignment requirement compliance matrix

“Schema evidence” below describes checked-in SQL only. A column or constraint does not prove that business behavior, encryption, or authorization is implemented.

| Requirement | Source-schema evidence | Assessment |
|---|---|---|
| Roles `ADMIN`, `CUSTOMER`, `DOCTOR`, `MANAGER` | V2 and the user-reported live `users_role_check` allow lowercase `admin`, `patient`, `doctor`, `staff`; the user reported zero local user rows at query time. | **Mismatch in the supplied V2/dump evidence.** V3 has been created and approved to enforce the canonical values, but was not applied. No automatic legacy-role mapping is approved; current data and other environments remain unverified. |
| Doctor sessions and session types | `sessions` has `doctor_id`, date/time, `session_type`, capacity, slot duration, fee and status. | **Partial.** `session_type` has no allowed-value check; bounds are only positive, not the required capacity 1–60 and duration 5–30. |
| Physical and online sessions | `sessions.room_id` is required for every row; `session_type` is a free-form string. | **Mismatch/partial.** Online sessions cannot omit a room under this schema; no source constraint distinguishes the two types. |
| Session statuses and overlap | Session check permits `scheduled`, `in_progress`, `completed`, `cancelled`; doctor/room FKs exist. | **Incomplete.** Required `OPEN` is absent; no overlap constraint or service logic is established by these SQL files. |
| Appointment numbering/capacity | Positive number, unique `(session_id, appointment_number)`, and session counters are present. | **Partial.** No database rule ties a booking number to `max_patients`; no allocator, concurrency protection, or never-reuse behavior is established. |
| One active appointment per patient/session | Patient and session FKs exist. | **Missing in schema.** No partial unique constraint for active bookings; service enforcement is not demonstrated by the schema. |
| Appointment lifecycle | Check allows `booked`, `confirmed`, `cancelled`, `completed`, `no_show`. | **Mismatch.** Required `ARRIVED` and `IN_CONSULTATION` are absent; `confirmed` is not in the specified lifecycle. |
| Payments | `payments` table has amount `NUMERIC(12,2)`, status/method fields and a unique appointment FK; appointment also has payment status. | **Present in schema, behavior unverified.** Unique appointment FK permits at most one payment record per appointment; confirm this meets the payment/refund/partial-payment requirements. |
| Medical records | `consultations` contains diagnosis, advice and prescription ciphertext-named fields linked to an appointment. | **Partial schema only.** No separate medical-history table is defined; no clinical access policy or record behavior is established. |
| Encrypted personal/medical fields | Ciphertext-named text fields exist for email, patient details, visit reason, consultation fields and chat messages; email/NIC HMAC columns exist. | **Not verified as encryption.** SQL types/names do not implement AES-256-GCM or per-value random IVs. An email HMAC-SHA256 lookup helper and BCrypt login verification are implemented, but NIC HMAC, field encryption, and key handling for encrypted data are not. |
| Chat messages | `chat_messages` stores a ciphertext-named message and sender/appointment FKs. | **Partial schema only.** No 1000-character validation, room lifecycle, privacy/authorization, or WebSocket behavior is proven. |
| Notifications | `notifications` has user, type, message, read flag and timestamp. | **Partial schema only.** No delivery behavior is established; `message` is plain `TEXT` in the schema. |
| Feedback | `feedback` has appointment/doctor FKs, rating check 1–5, comment and status. | **Partial schema only.** No submit/moderation behavior is established. Its appointment FK cascades on delete. |
| Audit logs | `audit_logs` records user/action/entity/IP/time fields. | **Partial schema only.** No append-only enforcement or audit events are established. User deletion sets the FK to null. |
| Historical retention | Several FKs use `ON DELETE RESTRICT` or `SET NULL`; others use `CASCADE`. | **Mismatch/risk.** Cascades from users to patients/doctors, appointments to chat/feedback, and users to notifications can remove related history. No general status-only retention policy is encoded. |
| Required keys, constraints, indexes | Source declares PK/FK/UNIQUE/NOT NULL/CHECK constraints and 11 explicit application indexes. | **Present in source; their definitions structurally match the user-supplied schema-only dump.** Copilot did not connect to PostgreSQL or independently verify the dump's origin/capture time. |
| Five failures / 15-minute login lockout | The supplied users definition has `locked` and `failed_login_attempts` but no `locked_until`; V4 adds that nullable timestamp. | **Application logic implemented and unit-tested; database persistence not verified.** V4 is created but not applied, and the entity mapping may not validate against a database without the new column. No concurrent PostgreSQL test was run. |
| Server-side JWT logout/revocation | The supplied dump has no `revoked_tokens` table; V5 defines a table keyed by `jti` with revocation and expiry timestamps. | **Application logic implemented and unit-tested; database persistence not verified.** V5 is created but not applied. The service stores token IDs only; no raw JWT values are stored. No PostgreSQL integration/concurrency test was run. |

The assignment baseline is the user-selected [Markdown specification](../assignment/assignment-specification.md), particularly its business rules, privacy, encryption, and database sections. The engineering interpretation is also recorded in [requirements-traceability.md](./requirements-traceability.md).

## 5. Critical problems

1. **Database connection and dump provenance were not independently verified by Copilot.** The user-supplied schema-only dump enables a complete source-to-dump structural comparison, with no application-table differences found. Copilot did not connect to PostgreSQL; the dump's origin/capture time and Flyway history rows remain user-supplied evidence.
2. **Historical data can be removed by cascades.** Source FKs include cascade deletes for patient/doctor profiles, chat messages, notifications, and feedback. This conflicts with BR-11's “records with history are never deleted” requirement unless a separately enforced deletion policy prevents those paths. See V2 FK actions.
3. **Schema labels are not evidence of encryption.** Ciphertext-named columns do not prove AES-256-GCM encryption, random IV use, or protection of stored values. The inspected Java entity/repository set contains no domain encryption mapping.

## 6. High-priority problems

1. **Role model mismatch:** source `users_role_check` conflicts with the assignment's four authenticated role names. Source: V2 `users_role_check`.
2. **Session model cannot represent the stated online case cleanly:** `sessions.room_id NOT NULL`; status check omits `OPEN`; capacity/duration checks do not enforce upper/lower assignment ranges; session type is unconstrained. Source: V2 `sessions`.
3. **Booking correctness is not guaranteed by the schema:** no active-booking uniqueness, capacity linkage, overlap protection, or transactional allocator is present. Existing uniqueness on `(session_id, appointment_number)` prevents duplicate pairs but does not guarantee no reuse or safe allocation. Source: V2 `appointments` and `sessions`.
4. **Appointment statuses conflict with required workflow:** `ARRIVED` and `IN_CONSULTATION` are missing from the check constraint. Source: V2 `appointments_status_check`.
5. **Application mapping does not cover most domain schema:** the CRUD demonstration and `users` have entity/repository mappings; the other domain tables remain unmapped. Existing JPA mappings do not validate those tables. Sources: [CrudTestRecord](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java), [CrudTestRepository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java), [User](../../backend/src/main/java/com/medichannel/backend/entity/User.java), and [UserRepository](../../backend/src/main/java/com/medichannel/backend/repository/UserRepository.java).
6. **Database credential fallback is tracked:** [application.properties](../../backend/src/main/resources/application.properties) contains an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment's environment-only secret requirement.
7. **Lockout schema migration is pending:** V4 adds `public.users.locked_until TIMESTAMPTZ NULL`, but the supplied database evidence reports no such column and V4 has not been applied. `User` now maps this field, so JPA schema validation may fail against a database that has not received V4. No database startup or compatibility test was performed.
8. **Token-revocation schema migration is pending:** V5 creates `public.revoked_tokens` with `jti` as its primary key and `revoked_at`/`expires_at` timestamps, but it is **created, not applied**. The supplied dump does not contain this table. The entity mapping and filter require it; runtime compatibility and fail-closed persistence behavior have not been verified against PostgreSQL.

## 7. Medium-priority problems

1. **Standalone schema omits V1's `crud_test_records`.** It is equivalent to V2's domain DDL, not the full Flyway-created structure.
2. **Payment cardinality needs confirmation.** `payments.appointment_id UNIQUE` models at most one payment row per appointment; assess compatibility with partial payments, retries, or refunds.
3. **Schedule timezone policy is not represented in SQL types.** Sessions use separate `DATE` and `TIME` fields; the assignment requires Asia/Colombo interpretation. Application-level timezone behavior remains unverified.
4. **Chat length and privacy are not constrained in schema.** The assignment specifies messages up to 1000 characters and strict patient/treating-doctor access; neither follows from the present columns/FKs.
5. **Deployment configuration only partially matches the selected assignment target.** The user selected Section 15 of the Markdown (Neon/Supabase, API/WebSockets on AWS EC2, frontend on Vercel) over the conflicting DEP-002 row and DOCX (Render/Railway for the API). The existing workflow deploys backend/frontend artifacts to AWS and does not provision PostgreSQL or deploy the frontend to Vercel. This does not identify which database the local instance is; confirm deployment separately before comparing it.

## 8. V3/V4/V5 migration status

V3, V4, and V5 are approved for migration-file creation only and have been created; **none has been applied**. No database update is claimed. The approved authentication contract and its mandatory conditions remain in force.

- **Role constraint and data compatibility:** V3 drops only `users_role_check` and adds a case-sensitive check for `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`; `role VARCHAR(30) NOT NULL` and all other objects remain unchanged. V3 performs no row conversion. Applying it will fail validation if any existing row contains a legacy or otherwise disallowed value. The user-reported zero-row result is historical evidence for one local query only, not proof of current data or other environments. Inspect the exact target's user rows and Flyway history before execution; do not infer role mappings.
- **Rollout and recovery:** do not apply V3 until the target data is compatible and the application version that writes canonical values is ready. PostgreSQL/Flyway normally runs this DDL transactionally, so a failed constraint validation should roll back the constraint replacement; verify this with a disposable-database migration test before any real execution. After a successful application, restoring the legacy constraint may fail if canonical values have been written; recovery must be planned as a reviewed forward migration/data plan, not an automatic rollback.
- **Timed lockout:** The login service implements five failed attempts followed by a 15-minute lock, expiry reset, and pessimistic-write account lookup in a transaction. The JPA entity maps nullable `locked_until`, and V4 adds that column. The supplied database evidence reports no `locked_until`, and V4 is **created, not applied**. The feature is not database-verified or production-ready until V4 is separately applied and verified against the intended target. Focused unit tests passed, but no real concurrent PostgreSQL test or database persistence test was performed.
- **JWT revocation:** `JwtService` issues random unique `jti` values and validates their presence; the filter checks server-side revocation before authenticating; logout persists only the current token ID and expiry. V5 creates `public.revoked_tokens` and an `expires_at` index to support later cleanup. **V5 is created, not applied.** No PostgreSQL integration/concurrency test was performed, so neither the native idempotent insert nor lookup behavior is verified on the target.
- **Expired revocation-record cleanup:** No scheduler was added. A later reviewed maintenance task can remove rows whose `expires_at` is at or before the current time. This does not make expired JWTs valid: `JwtService` rejects expired access tokens before the filter performs a revocation lookup. The `expires_at` index supports that future cleanup query.
- **Temporary staff passwords:** `active` supports account activation/deactivation, and `password_hash` supports storing a hash. The source/live `users` definition has no reported forced-password-change state. A persistent marker may be needed to enforce the required first-login password change.
- **Logout revocation:** the supplied 16-table list has no dedicated token-revocation table. Server-side logout revocation is approved in the authentication contract, but its persistence mechanism is unresolved; a revocation table is only a candidate, not an approved V3 design.
- **Existing fields:** `email_hmac` already has a unique constraint, so do not propose a duplicate uniqueness index without new evidence. The supplied dump confirms the `audit_logs` definition; append-only enforcement is not established by its DDL. No extra audit table is established as necessary.
- **Application behavior:** BCrypt password verification, email HMAC lookup, login/JWT issuance, JWT request filtering, current-token logout/revocation, and current-route authorization have code and focused unit tests; those do not prove full assignment behavior or database compatibility. Registration, secure first-ADMIN bootstrap, cookie/CSRF flow, audit event writing, domain ownership/privacy, AES-256-GCM field encryption, and STOMP authorization remain incomplete or unverified. First ADMIN must use a secure one-time server-side bootstrap with no hardcoded/default password. Cookie-authenticated WebSocket handshake remains provisional pending assignment and routing verification.

Any further migration proposal must remain forward-only, account for the reported database's V1/V2 history, reconcile `schema.sql`, include a data-impact/rollout/recovery review, and receive separate user approval before creation or execution. V3's creation approval does not authorize execution.

## 9. Recommended correction order

1. Preserve the supplied schema-only dump and its user-reported provenance alongside this report; no additional table DDL is needed for this source-to-dump structural reconciliation. Keep Flyway success-history claims explicitly attributed to the user's terminal evidence.
2. The canonical role names are approved and V3's role-check file is created; inspect exact target rows/history and resolve any legacy values before V3 execution. Resolve remaining physical/online room semantics, required status values, payment cardinality, and history-retention policy before proposing other schema changes.
3. Design reviewed, ordered migrations only for subsequently approved changes; do not edit V1/V2 in place. Assess existing-data compatibility, rollout, and recovery before any migration execution.
4. Implement and test service-level booking, authorization, privacy, encryption, and retention behavior; do not treat DDL presence as proof of these features.
5. Validate any later approved migrations and constraints against a disposable PostgreSQL 18.6 database, including concurrency and lifecycle boundaries, before deployment.

No database correction or migration execution was performed as part of this verification; the separately approved V3 file was created but not applied.

## 10. Questions requiring confirmation

1. Is any independent verification of the supplied dump's origin or capture time required? Do not provide credentials or connection strings. This report does not claim Copilot independently connected to the database.
2. Are other environments in scope, and have their user records and Flyway histories been inspected before any role mapping is proposed?
3. Before V3 execution, has the exact target's `users` data and Flyway history been inspected, and how should any legacy role values be handled? No automatic mapping is authorized.
4. Should online sessions have a nullable room, and what exact `session_type` values are approved?
5. Does the payment workflow permit one payment record per appointment, or can it require multiple/partial payment records?
6. Which historical records must survive account/session deletion, and should cascade paths be disallowed?
7. What approved ciphertext/IV storage format is intended for the required AES-256-GCM implementation?
