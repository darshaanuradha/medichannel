# MediChannel Technical Debt and Assignment Risks

## Scope

This register compares repository evidence with the authorized assignment brief. The requested Markdown specification is empty; the user authorized use of `docs/IT404050 Assignment 2 - MediChannel Brief.docx`. Live deployment and group-submission evidence are not available from source review. No credentials or secret values are included.

The assignment is worth 40% of the course continuous assessment, totals 100 marking points, is due 5 December 2026, and specifies a 10% late penalty. The remaining calendar time is short relative to the missing scope; prioritize critical-path and high-mark requirements, and report feasibility honestly.

## P0 — Security and privacy blockers

### API permits anonymous access (C: 10 marks; D: 12 marks)

`SecurityConfig.securityFilterChain` permits all requests, disables form login and HTTP Basic, and disables CSRF. Authentication, role enforcement, and patient ownership checks are absent. Any reachable API using this configuration has no application-level authorization boundary for its CRUD writes.

**Required direction:** Implement the assignment's identity design and enforce permissions in Spring Boot before adding sensitive domain APIs. Do not rely on frontend page guards.

### No clinical privacy boundary (C and D)

There are no backend policies preventing ADMIN/MANAGER from reading consultation notes, prescriptions, visit reasons, or chat messages. These tables are not yet exposed by domain APIs; the risk becomes critical when they are implemented without role/ownership checks.

**Required direction:** Make CUSTOMER ownership and treating-doctor access explicit; deny clinical-content access to MANAGER and ADMIN on REST and WebSocket paths; test denied access.

### Encryption and hashing are schema-only (D: 12 marks)

Schema columns named for ciphertext/HMAC exist, but no AES-256-GCM, per-value random IV, HMAC-SHA256, or BCrypt implementation was found. The required ciphertext/database-to-application evidence is absent.

**Required direction:** Implement and test cryptographic behavior before claiming protection. Keep key material outside Git and logs; use only fictional records.

### Tracked password fallback conflicts with secret policy (D)

`backend/src/main/resources/application.properties` contains a database-password fallback. The value is not reproduced. The assignment requires database/JWT/encryption secrets only from environment-based secret configuration and never committed.

**Risk/remediation:** Treat as a configuration exposure. Propose a safe removal and rotation plan; do not print the value or edit production configuration without approval.

## P1 — High-value missing functionality and correctness

### Booking correctness and concurrency (E: 10 marks; B: 12 marks)

No appointment Java entity, service, repository, or endpoint exists. The schema's unique `(session_id, appointment_number)` constraint is useful but does not implement atomic allocation, enforce capacity in a booking operation, prevent reuse, or safely handle simultaneous requests. Doctor/room overlap, one-active-appointment, booking cutoffs, estimates, cancellation, and state transitions have no service logic.

**Required direction:** Implement service transactions and appropriate database safeguards; test simultaneous final-slot requests, cancellation/rebooking, overlaps, and exact time boundaries before a live booking demo.

### Schema vocabulary and constraints conflict with BR-01/BR-08 (A: 10 marks; E: 10 marks)

- Current DB role constraint uses patient/staff vocabulary instead of CUSTOMER/MANAGER.
- `sessions.room_id` is NOT NULL although online sessions need no room.
- Session status constraint omits OPEN.
- Appointment status constraint omits ARRIVED and IN_CONSULTATION and includes CONFIRMED.
- Capacity/duration checks enforce positivity but not the full specified ranges.
- Some cascade relationships conflict with preserving historical records.

**Required direction:** Resolve role/state/room semantics against the instructor-approved brief before designing a new migration. Do not edit V1/V2 in place or silently alter the existing model.

### STOMP implementation and authorization absent (F: 12 marks)

The WebSocket dependency exists, but no STOMP broker, endpoint, message mapping, client, token authentication, per-subscription/message authorization, reconnect behavior, or notification delivery exists.

**Required direction:** Secure the connection and every subscription/message; implement private consultation participants, 1000-character validation, RT-01..RT-04, and WSS deployment. Do not expose destination names/token hand-off details until designed.

### Required DB seed data absent (A: 10 marks)

Schema/migrations contain domain tables and indexes but no seed script for fictional users in every role and appointments in every status. The assignment requires realistic fictional data.

**Required direction:** Create reproducible, non-sensitive seed data and verify it against constraints; no real NICs, phone numbers, or health information.

## P2 — Integration, performance, evidence, and delivery

### API and frontend are CRUD-only (B: 12 marks; G: 10 marks)

The only demonstrated frontend/backend data flow is CRUD-test. Several role pages are placeholders, dashboards use static values, auth forms are inert, and route groups do not protect pages. No domain API or pagination exists.

**Required direction:** Build complete vertical slices, not disconnected screens. Provide validation, field errors, loading/error/empty states, responsive behavior, and backend-driven results.

### Weak automated test coverage (J: 8 marks)

Only a Spring context-load test exists. TypeScript, lint, build, and CI health checks do not verify role permissions, booking rules, encryption, or real-time flows. No 30-case test table/report was found.

**Required direction:** Create at least 30 distinct test cases covering permissions, booking rules, encryption, and real-time behavior; run automated cases for core acceptance criteria and record actual results.

### Deployment target differs from assignment (I: 6 marks)

README and GitHub Actions describe AWS EC2. Assignment specifies free hosting with PostgreSQL first (Neon/Supabase), API/WebSockets (Render Docker/Railway), then frontend (Vercel). The workflow does not provision a DB, set up these providers, or define the `/api/v1` proxy; CI only probes that path on the frontend host.

**Required direction:** Select a permitted free host, verify WebSocket support, sleep/wake behavior, TLS, CORS, database connectivity, and same-origin/API routing. Treat actual URLs and existing host state as unverified.

### Performance requirements not implemented (I: 6 marks)

No doctor/specialisation list API or TTL cache invalidation exists. Next.js component caching and a client fetch `no-store` option do not establish the required public-data TTL, personal-response Cache-Control headers, or compression.

**Required direction:** Add and measure the specified cache behavior after public APIs exist; ensure personal/medical data is never publicly cached.

### Assignment roles and payments mismatch (A, G, H)

The README/frontend use PATIENT/STAFF terminology while the assignment uses CUSTOMER/MANAGER. Payment recording is required in manager features but `payments` is omitted from the assignment's minimum table list; it exists in the current schema.

**Required direction:** Confirm terminology and schema/API ownership before making compatibility changes.

### Submission and presentation evidence not in repository (J: 8 marks; K: 5 marks)

The group report (4,000-6,000 words), slides PDF, 8-10 minute backup recording, per-role live accounts, confidential peer assessments, and Week 16 presentation are not verifiable from checked-in source. The specified live demo also depends on missing booking, queue, chat, encryption, cancellation notification, and authorization flows.

**Required direction:** Track artifacts and external submission status separately from source completion. Never put test account credentials or peer assessments in GitHub.

### Git contribution requirement unverified

The brief requires branches/PRs and at least 60 meaningful commits with contributions from every member. CI is configured for PRs/pushes on `develop` and `main`; history and member contributions have not been audited.

**Required direction:** Have the group verify genuine contribution evidence. Do not create meaningless commits to satisfy a count.

## Specification and architecture uncertainties

1. `docs/assignment/assignment-specification.md` is empty; the current trace uses the DOCX only under explicit user authorization.
2. “Four roles” includes Guest plus four authenticated roles; confirm if the instructor expects a different interpretation.
3. The assignment's minimum DB table list omits `payments`, though manager payment behavior is explicit.
4. JWT issuer, REST token forwarding/validation, and STOMP token transport are not specified.
5. Live hosting, TLS termination, API proxy, service configurations, and platform accounts are unverified.

## Priority order

1. Remove/contain secret fallback and establish authentication, role authorization, ownership, and clinical-data privacy.
2. Resolve role/schema/state conflicts, then implement validated database/API foundations and concurrency-safe booking.
3. Implement secure STOMP events and encryption evidence.
4. Complete frontend vertical slices, manager/admin workflows, caching, and free-host deployment.
5. Deliver the >=30-case test evidence, group report, and presentation/demo artifacts.
