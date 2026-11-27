# MediChannel Decision Log

Record significant project decisions with their reason and effect. This log preserves the source decision made for the 27 November 2026 audit; it does not authorize implementation, migration, or deployment work.

## DEC-001 — Use populated Markdown specification and Section 15 deployment target

- **Date:** 27 November 2026
- **Decision maker:** User
- **Decision:** Treat `docs/assignment/assignment-specification.md` as the assignment authority for this audit and use its Section 15 deployment target.
- **Reason:** The Markdown specification is populated. After two deployment conflicts were identified, the user explicitly selected Section 15 over both the Markdown's DEP-002 row and the DOCX.
- **Known conflicts:** Section 15 specifies free services: PostgreSQL on Neon/Supabase, Spring API/WebSockets on three AWS EC2 servers, and frontend on Vercel. DEP-002 in the same Markdown file and the original DOCX instead name Render/Railway for the API.
- **Impact:** Engineering status, deployment target references, traceability, roadmap, and README use Section 15, not DEP-002. The DOCX and assignment Markdown remain unchanged.
- **Implementation effect:** Documentation only. No source, database, CI/CD, hosting, or deployment change is authorized by this decision.

## DEC-002 — Preserve existing CI/CD and hosting configuration

- **Date:** 27 November 2026
- **Decision maker:** User instruction
- **Decision:** Treat the existing workflow, automatic deployment, hosting, infrastructure, and branch merge process as protected. Any deployment-related proposal requires prior explanation of necessity, impact, risks, and rollback, plus explicit approval.
- **Evidence:** `.github/workflows/ci.yml` triggers on pushes and pull requests for `develop` and `main`; deployment is gated to successful jobs on a push to `main`. The current checkout/README use `dev`.
- **Impact:** The branch naming discrepancy is documented only. No CI/CD, hosting, branch, environment, or infrastructure settings were changed.

## DEC-003 — Do not assert live database or deployment state without verification

- **Date:** 27 November 2026
- **Decision maker:** Audit evidence rule
- **Decision:** Treat database name/version/Flyway history supplied by a developer as unverified until confirmed through approved read-only access. Treat workflow configuration as configuration evidence, not proof of a successful or live deployment.
- **Reason:** The read-only catalog session was not established and no production/live endpoint was tested.
- **Impact:** Current-state and database reports explicitly distinguish source definitions, supplied evidence, and independently verified runtime evidence.

## DEC-004 — Approve authentication and security architecture with conditions

- **Date:** 27 November 2026
- **Decision maker:** User.
- **Status:** APPROVED WITH CONDITIONS.
- **Approval:** The user approved canonical roles `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER` with unauthenticated Guest; Spring Boot JWT issuance/validation; 15-minute JWT lifetime; RS256; no refresh token initially; `__Host-medichannel_session` and its proposed HttpOnly/Secure/SameSite=Lax/Path=/, no-Domain flags; CSRF and Origin checks; five-failure/15-minute lockout; server-side logout revocation; strict backend ownership and clinical-data authorization; and a **provisional** cookie-authenticated WebSocket handshake.
- **Mandatory conditions:** (1) Do not map or migrate existing database role values until actual database records and Flyway migration history have both been inspected. (2) First ADMIN creation must use a secure, one-time server-side bootstrap; never use a hardcoded/default administrator password. (3) Cookie-authenticated WebSocket handshake remains provisional until assignment wording and existing deployment/routing compatibility are verified.
- **Reason:** Record the user's security architecture approval while retaining safeguards for unknown database contents, bootstrap secrets, and WebSocket routing.
- **Known unresolved matters:** Exact issuer/audience identifiers, claim serialization, key custody/rotation values, bootstrap inputs and trigger, CSRF token mechanism and trusted origin, lockout concurrency/reset semantics, revocation persistence, customer password recovery, actual role mapping, and WebSocket routing/assignment interpretation.
- **Effect:** Architectural direction is approved with conditions; authentication implementation remains NOT STARTED. This approval does not authorize application/source changes, schema changes, migration execution, database access, environment changes, CI/CD, hosting, infrastructure, or deployment work.
- **Next gate:** Resolve the conditions and implementation details, then obtain a separate implementation-task authorization. Do not begin implementation under this decision-log update.
