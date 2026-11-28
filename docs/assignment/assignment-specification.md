# MediChannel - Assignment 2 Specification

## 1. Assignment overview

| Item                              | Requirement                                                                                                                |
| --------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| Course                            | IT404050 Full Stack Development                                                                                            |
| Assessment                        | Assignment 2 (Group), practical continuous assessment                                                                      |
| Assignment title                  | MediChannel: Hospital Channelling and Appointment System                                                                   |
| Course weighting                  | 40%                                                                                                                        |
| Group size                        | Minimum 4 and maximum 5 students. Group sizes are fixed; requests to increase or decrease group size will not be accepted. |
| Issue date                        | 5 November 2026                                                                                                            |
| Submission deadline               | On or before 5 December 2026                                                                                               |
| Late submission                   | A late submission receives a 10% mark deduction.                                                                           |
| Submission method                 | To be announced; students must watch the LMS and class WhatsApp group.                                                     |
| Presentation                      | Every group presents its live system in Week 16; the schedule will be announced later.                                     |
| Required application technologies | Next.js frontend, Spring Boot REST API and WebSockets, PostgreSQL database only.                                           |

This specification was transcribed from the original eight-page `docs/IT404050 Assignment 2 - MediChannel Brief.docx`. It preserves the lecturer's requirements and does not state that repository features are implemented. The original brief says there are "four roles" but lists Guest plus CUSTOMER, DOCTOR, MANAGER, and ADMIN. This document treats Guest as the public actor and the other four as authenticated account roles; confirm with the lecturer if a different interpretation is intended.

## 2. Project objectives and scope

Lanka Care Hospital, Colombo, has 40 visiting doctors in 15 specialisations and more than 120 channelling sessions each week. The current process takes appointments by phone and records them on paper. The brief identifies repeated patient calls, duplicate appointment numbers, long waits without queue information, online consultations on doctors' personal messaging apps, phone calls after cancellations, and patient data in spreadsheets as problems to solve.

Build MediChannel so patients can book doctors for physical examinations or online consultations, follow the live queue, and consult through secure real-time chat. Hospital staff must be able to manage doctors, sessions, and patients.

The system must be:

- **Secure:** all personal and medical data is encrypted as specified below.
- **Reliable:** an appointment number is never issued twice.
- **Live:** required queue, availability, chat, and notification behavior uses WebSockets.
- **Hosted online:** use free hosting services and keep the system available until results are released.

All code, design, and writing must be the group's own work. Acknowledge external sources. Copying another group's work is academic misconduct. If AI tools are used, state which tools were used and for what, and ensure every member can explain every part.

## 3. Mandatory technology stack

| System area | Required technology                 |
| ----------- | ----------------------------------- |
| Frontend    | Next.js                             |
| Backend     | Spring Boot REST API and WebSockets |
| Database    | PostgreSQL                          |

These are the only application-stack technologies specified by the brief. STOMP is recommended for Spring Boot WebSockets. The brief also names Node.js runtime for the Next.js login-cookie route handler and names hosting providers in Section 15.

## 4. User roles and permissions

Public registration always creates a CUSTOMER. DOCTOR and MANAGER accounts are created only by an ADMIN. The first ADMIN is created at startup from environment variables. Every permission is checked on the server, including WebSocket messages.

| Actor                                | Required capabilities                                                                                                                                                                                                                   |
| ------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Guest                                | Search doctors and sessions; see numbers left live; read notices; register; log in.                                                                                                                                                     |
| CUSTOMER (patient)                   | Book physical and online appointments; see/cancel own appointments; follow the live queue; join own online consultation; read own consultation summary; give feedback; manage own profile.                                              |
| DOCTOR                               | See own sessions and patient lists; start a session; call the next patient; mark a patient COMPLETED or NO_SHOW; run online consultations; write notes and prescriptions.                                                               |
| MANAGER (Channelling Centre Manager) | Manage specialisations, rooms, doctor profiles, and sessions; create, edit, delay, or cancel sessions; check patients in at reception; record payments; book walk-in patients; manage notices and feedback; view dashboard and reports. |
| ADMIN (IT Administrator)             | Create DOCTOR and MANAGER accounts; list/search users; activate/deactivate accounts except own; reset staff passwords; view the audit log and system dashboard. Temporary passwords must be changed on first login.                     |

### Mandatory medical-data privacy boundary

ADMIN and MANAGER must never be able to read consultation notes, prescriptions, reasons for visit, or chat messages. The brief states that medical data is visible only to the patient and the treating doctor.

## 5. Functional requirements

### 5.1 Public and CUSTOMER features

1. **Search:** Find doctors by name, specialisation, date, and session type (`PHYSICAL` or `ONLINE`).
2. **Session details and availability:** Show date, time, room, fee, and numbers left. Update numbers left live after anyone books or cancels.
3. **Registration and login:** Collect full name, NIC, date of birth, gender, phone, email, address, and password. Validate on both client and server. Show one general error for a wrong login. Lock an account for 15 minutes after five failed login attempts.
4. **Booking:** Select a physical or online session, enter a reason for visit, and return an appointment number, estimated time, booking reference, and room for a physical appointment.
5. **My appointments:** Show upcoming and past appointments with status and payment status. For a running session show the live "now serving" number and how many patients are ahead.
6. **Cancellation:** Ask for confirmation and apply BR-07.
7. **Online consultation:** When the doctor starts the appointment, notify the customer and allow them to join a private real-time chat with that doctor.
8. **After the visit:** Allow the customer to read and print the consultation summary and prescription, and submit one feedback record containing a rating from 1 to 5 and a comment.
9. **Notifications:** In-app notification when the customer is three numbers away, is called, or their session is delayed or cancelled.

### 5.2 DOCTOR features

1. Show the doctor's own sessions and, per session, a patient list containing number, name, type, and check-in status.
2. Start a session, call the next patient, mark a patient COMPLETED or NO_SHOW, and end a session.
3. Every session/queue change updates patients' screens live.
4. For online appointments, open the consultation room, chat in real time, write diagnosis summary, advice, and prescription, then end the consultation.

### 5.3 MANAGER features

1. Manage specialisations, rooms, and doctor profiles containing name, SLMC registration number, specialisation, qualifications, fee, and bio.
2. Create, edit, delay, and cancel sessions. A delay recalculates estimated times. Cancelling a session cancels every appointment in it and notifies affected patients live.
3. Reception: search today's appointments, mark patients ARRIVED, record payment status PENDING or PAID and payment method CASH or CARD, and book walk-in patients.
4. Publish hospital notices; approve, hide, or delete feedback.
5. Dashboard and reports: today's sessions with live status; appointments per day; physical versus online; no-show rate; revenue; top doctors; and average rating per doctor. Calculate all numbers in the backend using SQL or JPA queries.

### 5.4 ADMIN features

1. Create DOCTOR and MANAGER accounts.
2. List and search users.
3. Activate or deactivate any account except the ADMIN's own.
4. Reset staff passwords; a temporary password must be changed at first login.
5. Provide an audit log of logins, account changes, session cancellations, and every opening of a consultation record. Each record includes user, action, time, and IP. The log cannot be edited and must never contain medical data.

## 6. Business rules (BR-01 to BR-11)

Enforce these rules in the Spring Boot service layer and, where suitable, with database constraints.

| ID    | Mandatory business rule                                                                                                                                                                                                                                         |
| ----- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| BR-01 | A session has one doctor, date, start and end time, type, maximum patients (1-60), minutes per patient (5-30), fee in LKR, and status (`SCHEDULED`, `OPEN`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED`). Physical sessions require a room; online sessions do not. |
| BR-02 | A doctor cannot have overlapping sessions, and a room cannot be used by two sessions at the same time.                                                                                                                                                          |
| BR-03 | Appointment numbers start at 1 in each session, are unique, are never reused, and never exceed maximum patients, including when two patients try to book the last number simultaneously.                                                                        |
| BR-04 | A patient can have only one active appointment in a session.                                                                                                                                                                                                    |
| BR-05 | Booking closes 1 hour before a physical session and 30 minutes before an online session.                                                                                                                                                                        |
| BR-06 | Estimated time = start time + (appointment number - 1) x minutes per patient + session delay.                                                                                                                                                                   |
| BR-07 | A patient may cancel an unpaid appointment until 3 hours before the session. Cancelled appointments are retained, not deleted.                                                                                                                                  |
| BR-08 | Physical status flow: `BOOKED` -> `ARRIVED` (at reception) -> `IN_CONSULTATION` -> `COMPLETED`; a patient not seen is `NO_SHOW`. Online appointments go from `BOOKED` to `IN_CONSULTATION` and then follow the applicable completion flow.                      |
| BR-09 | An online consultation room opens only when the doctor starts that appointment, admits only that patient and doctor, and becomes read-only when it ends.                                                                                                        |
| BR-10 | NIC must be a valid Sri Lankan NIC: 9 digits followed by V or X, or 12 digits. Phone format is `07XXXXXXXX`. Email and NIC are unique. Passwords have at least 8 characters and contain a letter, a number, and a symbol.                                       |
| BR-11 | Records with history are never deleted; change status instead. Times use the `Asia/Colombo` timezone. Money uses PostgreSQL `NUMERIC`.                                                                                                                          |

## 7. WebSocket and real-time requirements

Use Spring Boot WebSocket support. STOMP is recommended. Use `wss://` in production.

| ID    | Mandatory real-time behavior                                                                                                                  |
| ----- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| RT-01 | **Live queue:** the "now serving" number for a running session updates instantly for its patients, doctor, and manager.                       |
| RT-02 | **Live availability:** numbers left update for everyone viewing a session after every booking or cancellation.                                |
| RT-03 | **Online consultation chat:** private doctor-patient chat with typing indicator and connection status; messages are saved encrypted.          |
| RT-04 | **Notifications:** called, three numbers away, delayed, cancelled, and consultation started notifications are sent only to the affected user. |

### WebSocket security and resilience

- Authenticate the connection with the login token.
- Check permission on every subscription and every message.
- Validate chat message length up to 1000 characters.
- Reconnect automatically after a network drop.

## 8. Security and authentication requirements

1. Protect all personal and medical data.
2. Use HTTPS for every part of the application and WSS for production WebSockets.
3. Store passwords only as BCrypt hashes. Never store, log, or return plaintext passwords.
4. Validate every request.
5. Use JPA; do not build SQL from strings.
6. Show user-provided text safely.
7. Never put personal data, tokens, or stack traces in logs or error messages.
8. Check every permission on the server, including WebSocket traffic.
9. ADMIN and MANAGER must not access the protected clinical fields listed in Section 4.
10. Create the first ADMIN at startup using environment-supplied values. Create DOCTOR and MANAGER accounts only through ADMIN-authorized operations.
11. Store a signed, expiring JWT in an HTTP-only, Secure cookie set by a Next.js route handler running on Node.js.
12. Encryption keys, JWT secret, and database password come only from environment variables and are never committed to GitHub.

The brief does not specify which component issues/signs the JWT, the precise REST token-forwarding/validation contract, logout/invalidation behavior, or how the login token is passed to the STOMP connection. These design details must be agreed without weakening the stated cookie, authentication, and server-authorization requirements.

## 9. Personal and medical data encryption requirements

### At rest

Encrypt the following values using **AES-256-GCM**, with a fresh random IV for every encrypted value:

- Patient email, full name, NIC, date of birth, phone, and address.
- Appointment reason for visit.
- Consultation diagnosis, advice, and prescription.
- Chat messages.

The brief gives a JPA `AttributeConverter` as an example implementation technique, not an additional required framework.

### Search and uniqueness

Store separate **HMAC-SHA256** hashes for email and NIC to support login, uniqueness, and search over encrypted fields.

### Evidence

Provide a database screenshot showing unreadable ciphertext and show the same record correctly in the application to an authorized user. Use fictional data only.

Passwords are handled separately by BCrypt and must not be reversibly encrypted.

## 10. Backend architecture and API requirements

The Spring Boot backend must:

- Use layers: controller, service, repository, entity, and DTO.
- Use Bean Validation.
- Have one global error handler with a consistent JSON format.
- Return correct status codes: `200`, `201`, `204`, `400`, `401`, `403`, `404`, and `409`.
- Use Spring Security with role and ownership checks on the server.
- Configure CORS to allow only the frontend URL.
- Provide a health endpoint.
- Paginate long lists.
- Calculate dashboard/report values in backend SQL or JPA queries.
- Implement BR-01 through BR-11 in the service layer and use suitable database constraints.
- Provide Spring Boot WebSocket support for Section 7.

The brief does not prescribe exact business endpoint paths, request/response field names, pagination envelope, or error JSON property names. Define and document those API contracts; do not infer them from current placeholder pages or tables.

## 11. Frontend requirements

The Next.js frontend must:

- Use the App Router.
- Provide areas for public, patient, doctor, manager, and admin pages.
- Use reusable components with props.
- Use bound forms with validation errors displayed under each field.
- Provide loading, error, and empty states.
- Protect routes according to the authenticated user/role; backend authorization remains mandatory.
- Use one API helper configured by an environment variable.
- Be responsive for phones.
- Use a Next.js route handler running on Node.js to set the required authentication cookie.

## 12. Database requirements and required entities

Use PostgreSQL. The database must include at least these tables:

`users`, `patients`, `specialisations`, `doctors`, `rooms`, `sessions`, `appointments`, `consultations`, `chat_messages`, `notifications`, `feedback`, `notices`, and `audit_logs`.

The brief's functional section also requires payment recording; the minimum-table list does not explicitly name a `payments` table. The design must provide suitable payment persistence, but the exact table design is not specified here.

Database deliverables/constraints:

- Persist the payment information required by reception/manager workflows; the brief does not prescribe a table name or payment schema.
- Primary keys and appropriate foreign keys.
- `UNIQUE`, `NOT NULL`, and `CHECK` constraints.
- At least two indexes.
- ERD.
- `schema.sql`.
- Realistic seed data using fictional people only, covering every account role and every appointment status.
- Preserve historical records as required by BR-11.
- Monetary values use `NUMERIC`.

The brief requires seed data for every appointment status but does not separately enumerate a seed-data dataset beyond BR-08. Use the approved status flow and ensure the test data exercises each defined appointment status without inventing additional statuses.

## 13. Performance and caching requirements

For Week 16:

- Cache public doctor and specialisation lists with a TTL.
- Invalidate the relevant cache when data changes.
- Set correct `Cache-Control` headers.
- Use `no-store` for personal data.
- Enable response compression.

## 14. Testing requirements

The group report must include a test table with at least **30 test cases**, including tests for:

- Permissions.
- Booking rules.
- Encryption.
- Real-time behavior.

Test cases should verify the requirements in this document, including boundary values and concurrent booking. Record actual outcomes; a test that was not run must not be reported as passed.

The brief does not name a particular test framework or require that every case be automated. Use the required technology stack and report which cases are automated versus manually demonstrated.

## 15. Deployment and hosting requirements

Host the live system using free services. Deploy and verify in this order:

| Order | Component                      | Providers named in the brief                   |
| ----: | ------------------------------ | ---------------------------------------------- |
|     1 | PostgreSQL database            | Neon or Supabase                               |
|     2 | Spring Boot API and WebSockets | AWS EC2 3 SERVERS                              |
|     3 | Next.js frontend               | Vercel; update CORS with the live frontend URL |

Test all components using live URLs. Render free services may sleep when idle; open the API a few minutes before the presentation. Keep the system online until results are released.

The brief does not confirm that any named provider/account has been selected or that any deployment currently exists. Provider availability, free-tier limits, WebSocket support, TLS, and live URLs must be verified by the group.

## 16. Git and source-control requirements

- Use branches and pull requests.
- Make at least 60 meaningful commits, with commits from every group member.
- Do not commit secrets to the repository.
- Do not change the live system or repository after the deadline until results are released.
- All code, design, and writing must be the group's own work; acknowledge external sources.
- If AI tools are used, state which tools were used and for what. Every member must be able to explain every part.
- Individual marks may be adjusted by up to 20% (maximum 100) based on peer assessment, Git commits, presentation contribution, and answers. A member who did not contribute or cannot explain their work may receive a much lower mark, including zero.

## 17. Required deliverables

1. **Source code:** GitHub repository link and a README explaining how to run the project, environment-variable names, and live URLs.
2. **Live system:** live frontend URL and live API URL. Provide one test account for each account role in the submission form, not in GitHub.
3. **Group report:** PDF of 4,000-6,000 words containing:
   - Introduction.
   - Team and work plan.
   - Architecture diagram.
   - ERD and database design.
   - API design.
   - Security and encryption with evidence.
   - Real-time design.
   - Screenshots of main pages.
   - Deployment.
   - A test table with at least 30 cases, including permission, booking-rule, encryption, and real-time tests.
   - Reflection.
   - Short user manual for each role.
   - Contribution of each member.
4. **Presentation:** slides in PDF and a backup demo recording 8-10 minutes.
5. **Peer assessment:** one confidential form from every member; it will be provided later.

## 18. Demonstration requirements

The live-system demonstration must show all of the following:

1. A physical booking and an online booking.
2. The live queue in two browsers.
3. An online consultation chat.
4. A session cancellation notification.
5. Encrypted data in the database.
6. A patient blocked from a manager page or API.

The privacy demonstration must establish server/API denial, not only hide a frontend link.

## 19. Marking scheme and assessment criteria

| Criterion | Assessment                                                                                      |   Marks |
| --------- | ----------------------------------------------------------------------------------------------- | ------: |
| A         | Database design: PostgreSQL schema, constraints, relationships, indexes, seed data.             |      10 |
| B         | Spring Boot API: layered architecture, DTOs, validation, REST and status codes, error handling. |      12 |
| C         | Authentication, four roles, permissions and ownership checked on the server.                    |      10 |
| D         | Encryption and security with evidence.                                                          |      12 |
| E         | Physical and online booking rules, BR-01 to BR-11.                                              |      10 |
| F         | Real-time features with WebSockets, RT-01 to RT-04.                                             |      12 |
| G         | Next.js pages for every role, components, forms, states, usability.                             |      10 |
| H         | Feedback, notices, dashboards, reports.                                                         |       5 |
| I         | Caching, performance, deployment on free hosting.                                               |       6 |
| J         | Testing and documentation.                                                                      |       8 |
| K         | Final presentation, live demo, and answers to questions.                                        |       5 |
| **Total** |                                                                                                 | **100** |

### Assessment levels

| Level                 | Description                                                                                                     |
| --------------------- | --------------------------------------------------------------------------------------------------------------- |
| Excellent (85-100%)   | Everything in the criterion works on the live system, follows lecture best practices, and is clearly explained. |
| Good (65-84%)         | Works with small gaps or minor best-practice issues.                                                            |
| Satisfactory (45-64%) | Basic version works but important parts/rules are missing, or checks exist only in the frontend.                |
| Poor (0-44%)          | Missing, broken, insecure (for example plaintext passwords or secrets in GitHub), or cannot be explained.       |

## 20. Submission deadline and presentation requirements

### Deadline and submission

- Issued 5 November 2026.
- Submit on or before 5 December 2026.
- Late submission deduction: 10% of marks.
- Submission method will be announced later through the LMS/class WhatsApp group.
- Do not change the live system or repository after the deadline until results are released.

### Final presentation

- Every group presents the live system in Week 16; schedule to be announced.
- About 30 minutes per group: 10 minutes slides, 10 minutes live demo, 10 minutes questions.
- Every member must present and answer questions about their own work.

### Weekly milestones and course context

| Week | Milestone                                                                                                          |
| ---- | ------------------------------------------------------------------------------------------------------------------ |
| 1    | Form team and divide work; design ERD, API list, and page wireframes; create repository and deploy empty projects. |
| 2    | Database, authentication/roles, encryption, doctors, sessions, and booking rules.                                  |
| 3    | WebSocket features, all role pages, feedback, and notices.                                                         |
| 4    | Caching, full deployment and live testing, report, slides, and rehearsal.                                          |

Course topics named in the brief: Weeks 1 HTTP/REST/Git; Weeks 3-4 Next.js components/state/forms/fetch; Weeks 5-6 Node.js/validation/bcrypt/Vercel and login cookies; Weeks 7 and 12-13 SQL tables/keys/joins and reports; Weeks 8-9 Spring Boot/JPA/CRUD; Week 10 integration/CORS/deployment; Week 16 caching/WebSockets.

## 21. Requirement traceability checklist

All rows below identify assignment requirements and a suggested verification method. **Priority** records the force of the lecturer's language: explicit requirements are MUST; the brief's stated STOMP recommendation is SHOULD. No COULD requirements are added because the brief does not identify optional scope. These are verification methods, not test results or implementation claims.

| Requirement ID | Requirement                                                                                                                                                         | Priority | Verification method                                                                   |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------- | ------------------------------------------------------------------------------------- |
| ASM-001        | Group practical assignment, 40% weighting, group size 4-5.                                                                                                          | MUST     | Check group registration against the LMS/team record.                                 |
| ASM-002        | Submit by 5 Dec 2026; 10% late deduction; follow later-announced submission method.                                                                                 | MUST     | Confirm timestamp and submission channel with LMS instructions.                       |
| OBJ-001        | Solve the described hospital channeling, duplicate-number, queue, online-consultation, cancellation-notification, and spreadsheet-data problems.                    | MUST     | Demonstrate required user journeys on the hosted system.                              |
| TECH-001       | Use Next.js, Spring Boot REST/WebSockets, and PostgreSQL as the application stack.                                                                                  | MUST     | Review repository dependencies and running architecture.                              |
| ROLE-001       | Support Guest plus CUSTOMER, DOCTOR, MANAGER, and ADMIN account roles; CUSTOMER is public registration default.                                                     | MUST     | Register a new user and inspect server-created role; role-matrix API tests.           |
| ROLE-002       | Only ADMIN creates DOCTOR/MANAGER; bootstrap first ADMIN at startup from environment values.                                                                        | MUST     | Account-creation authorization and clean-start bootstrap tests.                       |
| ROLE-003       | Enforce all permissions on server, including WebSocket messages.                                                                                                    | MUST     | REST and STOMP allow/deny tests per role and resource.                                |
| PRIV-001       | ADMIN/MANAGER cannot read notes, prescriptions, visit reasons, or chat; only patient and treating doctor may read medical data.                                     | MUST     | Direct API and WebSocket denial tests for each restricted role.                       |
| FR-001         | Search doctors by name, specialisation, date, and PHYSICAL/ONLINE type.                                                                                             | MUST     | API/UI tests for each filter and combinations.                                        |
| FR-002         | Show session date, time, room, fee, numbers left; update availability live.                                                                                         | MUST     | Session detail checks and two-client booking/cancellation update test.                |
| FR-003         | Register/login with full name, NIC, DOB, gender, phone, email, address, password; client and server validation.                                                     | MUST     | Client and API field validation tests, valid/invalid profile cases.                   |
| FR-004         | Wrong login has one general error; lock account after 5 failed attempts for 15 minutes.                                                                             | MUST     | Compare wrong-login responses; test attempts 1-5, lock, and expiry.                   |
| FR-005         | CUSTOMER books physical/online session with reason and receives number, estimate, booking reference, physical room.                                                 | MUST     | End-to-end booking tests for both session types and response fields.                  |
| FR-006         | Show own upcoming/past appointments, status/payment status, now-serving and patients ahead for running session.                                                     | MUST     | Customer ownership, status, and queue calculation tests.                              |
| FR-007         | Cancel with confirmation under BR-07.                                                                                                                               | MUST     | UI confirmation plus unpaid/time-window/ownership tests.                              |
| FR-008         | Customer receives consultation-start notification and joins own private doctor chat.                                                                                | MUST     | Private-room lifecycle and participant authorization tests.                           |
| FR-009         | Customer reads/prints consultation summary and prescription after visit.                                                                                            | MUST     | Owner/treating-doctor access tests; print output review.                              |
| FR-010         | Customer may give one feedback with rating 1-5 and comment.                                                                                                         | MUST     | Duplicate-feedback and rating-boundary tests.                                         |
| FR-011         | Notify customer when 3 numbers away, called, or session delayed/cancelled.                                                                                          | MUST     | Event trigger and recipient-isolation tests.                                          |
| FR-012         | DOCTOR sees own sessions and patient list with number, name, type, check-in status.                                                                                 | MUST     | Doctor ownership and list field tests.                                                |
| FR-013         | DOCTOR starts/ends session, calls next, marks COMPLETED/NO_SHOW; every change updates patients live.                                                                | MUST     | State-transition and multi-client queue tests.                                        |
| FR-014         | DOCTOR conducts online consultation chat and records diagnosis, advice, prescription.                                                                               | MUST     | Participant, persistence, encryption, and consultation lifecycle tests.               |
| FR-015         | MANAGER manages specialisations, rooms, and doctor profiles with specified fields.                                                                                  | MUST     | CRUD, validation, role, and uniqueness tests.                                         |
| FR-016         | MANAGER creates/edits/delays/cancels sessions; delay recalculates estimates; cancellation cancels all appointments and notifies affected customers.                 | MUST     | Delay calculation and transactional cancellation/fan-out tests.                       |
| FR-017         | Reception search today, mark ARRIVED, record PENDING/PAID and CASH/CARD, book walk-ins.                                                                             | MUST     | Date filter, state/payment validation, walk-in and capacity tests.                    |
| FR-018         | MANAGER publishes notices and approves/hides/deletes feedback.                                                                                                      | MUST     | Public visibility and moderation authorization tests.                                 |
| FR-019         | Dashboard/report metrics are calculated in backend SQL/JPA: today sessions, daily bookings, type split, no-show rate, revenue, top doctors, average ratings.        | MUST     | Fixture-based aggregate query and permission tests.                                   |
| FR-020         | ADMIN creates DOCTOR/MANAGER, searches/lists users, deactivates any except self, resets staff password; temporary password changed on first login.                  | MUST     | Account lifecycle, self-deactivation denial, and first-login reset tests.             |
| FR-021         | Audit log records login, account changes, session cancellations, consultation-record openings with user/action/time/IP; immutable and contains no medical data.     | MUST     | Event coverage, immutability, attribution, and payload-redaction tests.               |
| BR-01          | Session fields, capacity 1-60, slot duration 5-30, LKR fee/status; physical requires room and online does not.                                                      | MUST     | Boundary/enum/schema tests for all stated fields and session types.                   |
| BR-02          | Doctor and room sessions cannot overlap.                                                                                                                            | MUST     | Same-doctor, same-room, boundary-adjacent, and concurrent-write tests.                |
| BR-03          | Numbers start at 1, unique, never reused, within capacity even under simultaneous booking.                                                                          | MUST     | Concurrent last-slot requests, cancellation/rebooking and sequence tests.             |
| BR-04          | One active appointment per patient per session.                                                                                                                     | MUST     | Sequential and concurrent duplicate-booking tests.                                    |
| BR-05          | Physical booking closes 1 hour before; online closes 30 minutes before.                                                                                             | MUST     | Just-before, exact-cutoff, and just-after tests for both types.                       |
| BR-06          | Estimate formula uses start, number, slot duration, session delay.                                                                                                  | MUST     | Formula tests for first/later number and varied delay.                                |
| BR-07          | Only unpaid appointment can be cancelled up to 3 hours before; keep cancelled record.                                                                               | MUST     | Paid/unpaid, exact cutoff, ownership, retention tests.                                |
| BR-08          | Physical BOOKED -> ARRIVED -> IN_CONSULTATION -> COMPLETED; NO_SHOW; online skips ARRIVED.                                                                          | MUST     | Valid/invalid transition tests for both types and roles.                              |
| BR-09          | Room opens when doctor starts appointment, admits only patient/doctor, read-only after end.                                                                         | MUST     | Early join, wrong participant, third party, ended-room write tests.                   |
| BR-10          | Sri Lankan NIC formats, `07XXXXXXXX` phone, unique email/NIC, password 8+ with letter/number/symbol.                                                                | MUST     | Boundary and duplicate-field tests on client and server.                              |
| BR-11          | Keep historical records; use status not deletion; Asia/Colombo times; NUMERIC money.                                                                                | MUST     | Delete/history checks, timezone boundary tests, numeric monetary tests.               |
| RT-01          | Live now-serving number to session patients, doctor, manager.                                                                                                       | MUST     | Multi-client queue update test.                                                       |
| RT-02          | Live availability to viewers after every booking/cancellation.                                                                                                      | MUST     | Booking/cancel event and failed-transaction tests.                                    |
| RT-03          | Private doctor-patient chat, typing, connection status, encrypted stored messages.                                                                                  | MUST     | Privacy, persistence/ciphertext, connection/typing tests.                             |
| RT-04          | Called, 3-away, delay, cancel, consultation-start notifications to affected user only.                                                                              | MUST     | Trigger and recipient-isolation tests for each event.                                 |
| RT-TECH-001    | Use Spring WebSocket; STOMP is recommended; production transport is WSS.                                                                                            | SHOULD   | Review implementation protocol and verify WSS endpoint in deployed system.            |
| RT-SEC-001     | Authenticate WebSocket with login token; authorize each subscription/message; chat max 1000 chars; auto-reconnect.                                                  | MUST     | Invalid/expired token, unauthorized destination, 1000/1001 boundary, reconnect tests. |
| SEC-001        | HTTPS for every part; WSS for production sockets.                                                                                                                   | MUST     | TLS checks for deployed web/API/WS paths and relevant service connections.            |
| SEC-002        | BCrypt only for passwords; never store/log/return plaintext.                                                                                                        | MUST     | Hash verification and response/log scans using synthetic credentials.                 |
| SEC-003        | Signed JWT with expiry in HTTP-only, Secure cookie set by Next route handler using Node.js.                                                                         | MUST     | Cookie flag/expiry and authentication-flow tests.                                     |
| SEC-004        | Encryption keys, JWT secret, DB password only from environment; never commit.                                                                                       | MUST     | Secret scan and safe deployment configuration review.                                 |
| SEC-005        | AES-256-GCM, random IV per value for all specified personal/medical fields.                                                                                         | MUST     | Field coverage, random-IV, round-trip, tamper, DB ciphertext tests.                   |
| SEC-006        | HMAC-SHA256 email/NIC hashes in separate columns for login, uniqueness, search.                                                                                     | MUST     | Search/uniqueness tests without plaintext lookup storage.                             |
| SEC-007        | Validate every request; use JPA, not string-built SQL; render user text safely.                                                                                     | MUST     | API validation, persistence review, injection-shaped input and output-encoding tests. |
| SEC-008        | No personal data/tokens/stack traces in logs or error messages.                                                                                                     | MUST     | Synthetic marker log/response scans.                                                  |
| SEC-009        | Show DB ciphertext evidence and correct authorized application display.                                                                                             | MUST     | Review screenshot/evidence pair using fictional data and authorized account.          |
| API-001        | Layered controller/service/repository/entity/DTO backend.                                                                                                           | MUST     | Code architecture review and endpoint tests.                                          |
| API-002        | Bean Validation and one consistent global JSON error handler.                                                                                                       | MUST     | Invalid-request and error-contract tests.                                             |
| API-003        | Correct HTTP statuses 200, 201, 204, 400, 401, 403, 404, 409.                                                                                                       | MUST     | API contract tests for success and each applicable error.                             |
| API-004        | Spring Security role and ownership checks; CORS only frontend URL.                                                                                                  | MUST     | Role/ownership/preflight tests from approved origins.                                 |
| API-005        | Health endpoint and pagination for long lists.                                                                                                                      | MUST     | Health smoke test and pagination boundary/order tests.                                |
| FE-001         | Next.js App Router areas for public, patient, doctor, manager, admin.                                                                                               | MUST     | Route inventory and role-flow browser tests.                                          |
| FE-002         | Reusable components with props.                                                                                                                                     | MUST     | Component review and focused UI tests.                                                |
| FE-003         | Bound forms with field errors below fields.                                                                                                                         | MUST     | Form submission and per-field validation browser tests.                               |
| FE-004         | Loading, error, and empty states.                                                                                                                                   | MUST     | Browser tests for each state.                                                         |
| FE-005         | Route protection and one environment-configured API helper.                                                                                                         | MUST     | Direct URL unauthenticated/role tests and API-client usage review.                    |
| FE-006         | Responsive phone experience.                                                                                                                                        | MUST     | Responsive viewport/browser checks.                                                   |
| DB-001         | Required tables and relational primary/foreign-key integrity.                                                                                                       | MUST     | ERD/schema review and disposable-PostgreSQL constraint tests.                         |
| DB-002         | UNIQUE, NOT NULL, CHECK constraints and at least two indexes.                                                                                                       | MUST     | Schema inspection and constraint/index tests.                                         |
| DB-003         | ERD and `schema.sql`.                                                                                                                                               | MUST     | Deliverable existence and consistency review.                                         |
| DB-004         | Fictional seed users for each role and appointments covering every status.                                                                                          | MUST     | Seed-data coverage assertions and synthetic-data review.                              |
| DB-005         | Persist payments required by reception workflows; exact payment schema is unspecified.                                                                              | MUST     | Review payment persistence and test PENDING/PAID and CASH/CARD recording.             |
| PERF-001       | TTL cache public doctor/specialisation lists; invalidate on data change.                                                                                            | MUST     | Cache TTL and write-invalidation tests.                                               |
| PERF-002       | Correct Cache-Control; `no-store` for personal data.                                                                                                                | MUST     | Response-header checks for public/private endpoints.                                  |
| PERF-003       | Response compression.                                                                                                                                               | MUST     | Compressed response verification.                                                     |
| TEST-001       | Report contains at least 30 test cases.                                                                                                                             | MUST     | Count and review report test table.                                                   |
| TEST-002       | Include permission, booking, encryption, and real-time tests.                                                                                                       | MUST     | Categorize and review cases; compare actual results.                                  |
| DEP-001        | Free hosting; deploy database, API/WebSockets, frontend in that order.                                                                                              | MUST     | Verify provider, deployment sequence, live URLs and connectivity.                     |
| DEP-002        | Database on Neon/Supabase; API/WebSockets on Render Docker/Railway; frontend on Vercel; configure live-origin CORS.                                                 | MUST     | Provider/config review and live CORS/API/WebSocket smoke tests.                       |
| DEP-003        | Keep live system available until results; wake sleeping Render API before presentation.                                                                             | MUST     | Availability check and presentation runbook.                                          |
| GIT-001        | Use branches and pull requests.                                                                                                                                     | MUST     | Review branch and PR history.                                                         |
| GIT-002        | At least 60 meaningful commits with contribution from every member.                                                                                                 | MUST     | Audit commit history and member attribution.                                          |
| GIT-003        | No secrets in repository; use only fictional patient data.                                                                                                          | MUST     | Secret scan and seed/demo data review.                                                |
| DEL-001        | GitHub source link and README with run steps, environment setting names, live URLs.                                                                                 | MUST     | Fresh setup walkthrough and README/link review; no secret values.                     |
| DEL-002        | Submit live frontend/API URLs and one account per role in submission form, not GitHub.                                                                              | MUST     | Manual submission checklist and role login tests; do not commit credentials.          |
| DEL-003        | 4,000-6,000 word report with all sections listed in Section 17.                                                                                                     | MUST     | Word count and report-content checklist.                                              |
| DEL-004        | Slides PDF and 8-10 minute backup recording.                                                                                                                        | MUST     | Open files, verify recording duration and content.                                    |
| DEL-005        | Confidential peer assessment from every member.                                                                                                                     | MUST     | Human confirmation through course process; do not store publicly.                     |
| DEMO-001       | Demonstrate physical/online booking, two-browser queue, chat, cancellation notification, ciphertext and correct app display, patient blocked from manager page/API. | MUST     | Live rehearsal against every listed demonstration item; verify denial at server/API.  |
| PRES-001       | Week 16, about 30 minutes: 10 slides, 10 live demo, 10 questions.                                                                                                   | MUST     | Timed full rehearsal; final schedule is external and currently unannounced.           |
| PRES-002       | Every member presents and answers for their own work.                                                                                                               | MUST     | Per-member rehearsal/questions and contribution evidence.                             |
| ACAD-001       | Group's own work; acknowledge external sources; disclose AI tools/use; every member can explain all work.                                                           | MUST     | Report acknowledgement and individual presentation review.                            |
| FREEZE-001     | Do not change live system or repository after deadline until results are released.                                                                                  | MUST     | Group release/freeze checklist after submission.                                      |

## Repository alignment and verification limits (non-normative)

The following are observations about the repository reviewed while preparing this specification; they do not change the assignment requirements:

- The designated Markdown source `docs/assignment/assignment-specification.md` was empty before this document was created. The DOCX brief is the source transcribed here.
- Current backend source implements health checks and CRUD-test operations, not the assignment's authentication, appointment, consultation, or real-time workflows. Current frontend role routes include patient/staff labels and placeholders.
- Current security code permits all requests; do not treat it as satisfying the server-authorization requirement.
- Current schema uses patient/staff role values, requires a room on every session, and has session/appointment status constraints that differ from BR-01/BR-08.
- The database schema includes `payments`, although the assignment's minimum-table list omits it while manager payment recording is required.
- Existing repository deployment docs/workflow describe AWS EC2, while this assignment requires free hosting. Live hosting, TLS/WSS, same-origin API routing, group contribution records, and external submission status were not verified.
- No implementation is marked complete by this specification. Use `docs/engineering/current-state.md` for source-status findings and this document for lecturer requirements.
