# MediChannel Database Schema Verification Report

**Review date:** 28 November 2026
**Scope:** Read-only verification; no database or application data was changed. The user selected the populated `docs/assignment/assignment-specification.md` as the assignment authority and its Section 15 deployment target over DEP-002 and the DOCX; see `decision-log.md`.

## 1. Executive summary

The initial evidence for this report was a user-supplied schema-only dump and user-reported V1/V2 query output. In later work on 28 November 2026, Copilot directly verified the local `medichannel_dev` database using read-only PostgreSQL catalog queries and a Spring application-context test with synthetic configuration. The evidence sources are kept distinct below.

Source review and comparison against the user-supplied PostgreSQL 18.6 schema-only dump found:

- V1 defines `crud_test_records`; V2 defines 14 MediChannel domain tables and 11 explicit indexes.
- Normalized DDL in V2 and `database/schema.sql` is equivalent. The standalone schema has transaction markers and omits V1's CRUD-test table.
- All 15 application-table definitions in the dump match their V1/V2 definitions, including columns, types, nullability, defaults, identity properties, keys, constraints, foreign-key actions, and explicit indexes.
- The dump contains one additional, expected Flyway metadata table, `flyway_schema_history`; it is not application schema.
- `crud_test_records`, `users`, and `revoked_tokens` are mapped by JPA entities/repositories; other domain tables remain unmapped.
- Remaining source-level mismatches with the assignment affect online sessions, booking integrity, lifecycle statuses, encryption coverage, and historical retention.

The user reports that the supplied schema-only dump was produced from `medichannel_dev` using PostgreSQL/pg_dump 18.6. Copilot inspected the dump file itself; its origin and capture time are not independently verified. It contains 15 application tables plus `flyway_schema_history`, 16 tables total. It represents the earlier V1/V2 structure, including the lowercase role constraint and absence of `locked_until`. A subsequent direct read-only check verified the local database at V1-V5, including the canonical role constraint, `locked_until`, and `revoked_tokens`; `users` had zero rows at that query time.

V3 (canonical role constraint), V4 (`locked_until TIMESTAMPTZ NULL`), and V5 (server-side JWT revocation records) were subsequently verified on local `medichannel_dev`. Flyway reported the schema up to date; no migration ran during that verification. The supplied dump predates those changes and does not establish the state of any other database.

**Verification outcome:** The dump's origin/capture time and its Flyway history rows remain unverified. The dump provides complete structural evidence for a source-to-V1/V2 comparison; no application-table structural differences were found. Later read-only checks verified local `medichannel_dev` at V1-V5 and JPA validation succeeded; Flyway reported the schema up to date and no migration ran. The users table had zero rows at that check. No row fields were selected, and no data was written. These findings do not establish another environment or current data after the recorded check. The authentication contract remains **APPROVED WITH CONDITIONS**: inspect the exact target before future migration work; first ADMIN creation must use the secure one-time server-side bootstrap; and the cookie-authenticated WebSocket handshake remains provisional pending assignment-wording and routing-compatibility verification.

## 2. Actual database structure

### Connection and evidence

| Check | Result |
|---|---|
| Earlier Copilot-led attempt | A readiness probe received a response, but the subsequent read-only catalog session was not established. This was a blocked attempt, not a successful database inspection. |
| Earlier user-performed session | User reported a PostgreSQL 18.6 connection to `medichannel_dev`, successful V1/V2 history, and zero users. These historical outputs were not the later Copilot query. |
| Later Copilot verification | On 28 November 2026, read-only catalog queries and the application-context test verified local `medichannel_dev` at V1-V5; JPA validation succeeded and Flyway reported the schema up to date. No migration ran during verification. The `users` table had zero rows at query time. |
| `public` table count | User supplies the complete list below: 15 application tables and one Flyway metadata table, 16 total. |
| `public.users` | User reports 10 columns, a primary key, unique `email_hmac`, a role CHECK allowing `admin`, `patient`, `doctor`, `staff`, and a non-negative failed-login CHECK. `\d+ public.users` reportedly confirmed the live table definition and foreign-key references. |
| User-role distribution | User reports the query returned zero rows. |
| Lock expiry | User reports no `locked_until` column. |
| Supplied schema-only dump | Copilot read `Desktop/medichannel-public-schema.sql` as a file. The user identifies it as a pg_dump 18.6 schema-only dump from `medichannel_dev`; Copilot did not establish that connection or independently verify the dump's origin. |
| Counts verified directly in dump | 16 tables (15 application + 1 Flyway metadata), 17 FKs, 18 CHECKs, 12 additional UNIQUE constraints excluding PKs, and 12 explicit `CREATE INDEX` statements (11 application + 1 metadata). |
| Copilot database access | Read-only access to local `medichannel_dev` was performed in later work. The current audit did not access a database. The supplied dump's provenance remains unverified; detailed dump structure below comes from inspection of the file itself. |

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
| V3 | Canonical user-role constraint | Replaces the lowercase V2 role check with the four canonical account roles |
| V4 | User lock expiry | Adds nullable `users.locked_until` |
| V5 | Revoked JWT tracking | Adds `revoked_tokens` and its expiry index |

Prior read-only verification recorded V1-V5 successful/up to date on local `medichannel_dev`; Flyway reported no pending migration. The V2 DDL and [`database/schema.sql`](../../database/schema.sql) agree for all 14 domain tables and 11 explicit indexes after disregarding comments and the standalone file’s `BEGIN`/`COMMIT` wrapper. `schema.sql` does not include V1’s CRUD table or V3-V5 changes, so it is not the union of all current migration DDL. This is a source difference, not evidence that local `medichannel_dev` is missing those objects; other environments remain unverified.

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

The migration directory contains V1-V5, following `V<version>__<description>.sql`. The supplied schema-only dump predates V3-V5 and therefore cannot confirm their history records. The later local read-only verification and Spring context test recorded all five migrations up to date; Flyway ran no migration during that verification. The original source-to-dump structural comparison below is limited to V1/V2.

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
- **Not verified:** the supplied dump's independent provenance/currentness and its embedded Flyway history row contents. Later direct verification established local `medichannel_dev` at V1-V5 at the time checked, but does not validate the dump's origin or any other environment.

No table, column, constraint, FK action, or explicit application-index difference between the supplied dump and the inspected V1/V2 source was found. This is a structural comparison only; the schema-only dump contains no application row data and does not prove runtime business behavior. V3-V5 were later applied to the local database before the read-only verification; their presence there does not alter the older dump's V1/V2 evidence.

## 4. Assignment requirement compliance matrix

“Schema evidence” below describes checked-in SQL only. A column or constraint does not prove that business behavior, encryption, or authorization is implemented.

| Requirement | Source-schema evidence | Assessment |
|---|---|---|
| Roles `ADMIN`, `CUSTOMER`, `DOCTOR`, `MANAGER` | V2 and the earlier schema-only dump use lowercase legacy values. V3 replaces that check with the canonical roles; the later local verification recorded V3 applied. | **Mismatch in the older V2/dump evidence; resolved in the verified local schema.** Other environments and any legacy account records remain unverified; no automatic role mapping is approved. |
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
| Five failures / 15-minute login lockout | The earlier dump has `locked` and `failed_login_attempts` but no `locked_until`; V4 adds that nullable timestamp. | **Application logic and local schema are verified; concurrency is not.** The later local check confirmed `locked_until`; no concurrent PostgreSQL stress test was run. |
| Server-side JWT logout/revocation | The earlier dump has no `revoked_tokens` table; V5 defines a table keyed by `jti` with revocation and expiry timestamps. | **Application logic and local schema are verified; concurrency is not.** The later local check confirmed the table/index; the service stores token IDs only, never raw JWTs. Other environments remain unverified. |

The assignment baseline is the user-selected [Markdown specification](../assignment/assignment-specification.md), particularly its business rules, privacy, encryption, and database sections. The engineering interpretation is also recorded in [requirements-traceability.md](./requirements-traceability.md).

## 5. Critical problems

1. **Database and dump evidence have different provenance.** The user-supplied schema-only dump enables a complete source-to-dump V1/V2 structural comparison, with no application-table differences found; its origin/capture time remains unverified. A later direct read-only check verified local `medichannel_dev` at V1-V5, but not any other environment.
2. **Historical data can be removed by cascades.** Source FKs include cascade deletes for patient/doctor profiles, chat messages, notifications, and feedback. This conflicts with BR-11's “records with history are never deleted” requirement unless a separately enforced deletion policy prevents those paths. See V2 FK actions.
3. **Schema labels are not evidence of encryption.** Ciphertext-named columns do not prove AES-256-GCM encryption, random IV use, or protection of stored values. The inspected Java entity/repository set contains no domain encryption mapping.

## 6. High-priority problems

1. **Role model mismatch:** source `users_role_check` conflicts with the assignment's four authenticated role names. Source: V2 `users_role_check`.
2. **Session model cannot represent the stated online case cleanly:** `sessions.room_id NOT NULL`; status check omits `OPEN`; capacity/duration checks do not enforce upper/lower assignment ranges; session type is unconstrained. Source: V2 `sessions`.
3. **Booking correctness is not guaranteed by the schema:** no active-booking uniqueness, capacity linkage, overlap protection, or transactional allocator is present. Existing uniqueness on `(session_id, appointment_number)` prevents duplicate pairs but does not guarantee no reuse or safe allocation. Source: V2 `appointments` and `sessions`.
4. **Appointment statuses conflict with required workflow:** `ARRIVED` and `IN_CONSULTATION` are missing from the check constraint. Source: V2 `appointments_status_check`.
5. **Application mapping does not cover most domain schema:** the CRUD demonstration and `users` have entity/repository mappings; the other domain tables remain unmapped. Existing JPA mappings do not validate those tables. Sources: [CrudTestRecord](../../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java), [CrudTestRepository](../../backend/src/main/java/com/medichannel/backend/repository/CrudTestRepository.java), [User](../../backend/src/main/java/com/medichannel/backend/entity/User.java), and [UserRepository](../../backend/src/main/java/com/medichannel/backend/repository/UserRepository.java).
6. **Database credential fallback is tracked:** [application.properties](../../backend/src/main/resources/application.properties) contains an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment's environment-only secret requirement.
7. **Lockout concurrency remains unverified:** V4's `public.users.locked_until TIMESTAMPTZ NULL` was present on the verified local database and JPA validation succeeded. No concurrent PostgreSQL login-failure test was performed; other environments remain unverified.
8. **Revocation persistence concurrency remains unverified:** V5's `public.revoked_tokens` and expiry index were present on the verified local database. No concurrent PostgreSQL insert/lookup test was performed; other environments remain unverified.

## 7. Medium-priority problems

1. **Standalone schema omits V1's `crud_test_records`.** It is equivalent to V2's domain DDL, not the full Flyway-created structure.
2. **Payment cardinality needs confirmation.** `payments.appointment_id UNIQUE` models at most one payment row per appointment; assess compatibility with partial payments, retries, or refunds.
3. **Schedule timezone policy is not represented in SQL types.** Sessions use separate `DATE` and `TIME` fields; the assignment requires Asia/Colombo interpretation. Application-level timezone behavior remains unverified.
4. **Chat length and privacy are not constrained in schema.** The assignment specifies messages up to 1000 characters and strict patient/treating-doctor access; neither follows from the present columns/FKs.
5. **Deployment configuration only partially matches the selected assignment target.** The user selected Section 15 of the Markdown (Neon/Supabase, API/WebSockets on AWS EC2, frontend on Vercel) over the conflicting DEP-002 row and DOCX (Render/Railway for the API). The existing workflow deploys backend/frontend artifacts to AWS and does not provision PostgreSQL or deploy the frontend to Vercel. This does not identify which database the local instance is; confirm deployment separately before comparing it.

## 8. V3/V4/V5 migration status

V3, V4, and V5 were verified up to date on local `medichannel_dev` in the later read-only check. Flyway reported the schema current; no migration ran during that verification. The supplied schema-only dump predates those migrations and is evidence only for the earlier V1/V2 structure. No claim is made about other environments.

- **Canonical role constraint:** V3 replaces only `users_role_check` with a case-sensitive check for `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`; it does not convert rows. The local verification found zero users at the time checked. Do not infer values or role mappings in other environments.
- **Timed lockout:** The login service implements five failed attempts followed by a 15-minute lock, expiry reset, and pessimistic-write account lookup in a transaction. JPA validation and the V4 `locked_until` column were verified locally. No concurrent PostgreSQL login-failure test was performed.
- **JWT revocation:** `JwtService` issues random unique `jti` values; the filter checks server-side revocation before authenticating; logout persists only the current token ID and expiry. V5's `public.revoked_tokens` table and expiry index were verified locally. No concurrent PostgreSQL insert/lookup test was performed.
- **Expired revocation-record cleanup:** No scheduler was added. A later reviewed maintenance task can remove rows whose `expires_at` is at or before the current time. Expired JWTs remain invalid because JWT expiry is checked before revocation lookup.
- **Temporary staff passwords:** `active` supports account activation/deactivation and `password_hash` stores the hash. No persistent forced-password-change state was found; this remains a requirement gap.
- **Existing fields:** `email_hmac` already has a unique constraint, so do not propose a duplicate uniqueness index without new evidence. Append-only audit-log enforcement is not established by the DDL.
- **Application behavior:** Login/JWT issuance, revocation-aware filtering, logout, CUSTOMER registration, password hashing, email encryption/HMAC, BFF cookies, CSRF/Origin checks, and current-route authorization have focused tests and/or prior synthetic local verification. These do not prove healthcare ownership/privacy, full-field encryption, audit-event writing, STOMP authorization, or all assignment behavior. First ADMIN bootstrap remains unexecuted; the WebSocket handshake remains provisional.

Any future migration proposal must be separately authorized, preserve migration history, reconcile `schema.sql`, and include data-impact, compatibility, rollout, and recovery analysis before execution. The current audit performed no database operation.

## 9. Recommended correction order

1. Preserve the user-supplied schema-only dump and label its source/capture time as unverified. Keep its V1/V2 structural comparison separate from the later direct local V1-V5 verification.
2. Before any work on another environment, obtain its approved read-only schema/history/data evidence. Do not infer role mappings from the local zero-row check.
3. Resolve remaining physical/online room semantics, required statuses, booking invariants, payment cardinality, and history retention before proposing schema changes. Do not edit V1-V5 in place.
4. Implement and test service-level booking, authorization, privacy, encryption, and retention behavior; do not treat DDL presence as proof of these features.
5. Validate any later approved migrations and constraints against a disposable PostgreSQL 18.6 database, including concurrency and lifecycle boundaries, before deployment.

No database correction or migration execution was performed as part of the current audit. Earlier local checks found V1-V5 already applied and Flyway up to date.

## 10. Questions requiring confirmation

1. Is further trusted confirmation of the supplied dump's origin/capture time required? Do not provide credentials or connection strings; local `medichannel_dev` V1-V5 was separately verified read-only.
2. Are other environments in scope, and have their user records and Flyway histories been inspected before any role mapping or migration is proposed?
3. How should any legacy role values in an unverified environment be handled? No automatic mapping is authorized.
4. Should online sessions have a nullable room, and what exact `session_type` values are approved?
5. Does the payment workflow permit one payment record per appointment, or can it require multiple/partial payment records?
6. Which historical records must survive account/session deletion, and should cascade paths be disallowed?
7. What approved ciphertext/IV storage format is intended for the required AES-256-GCM implementation?
