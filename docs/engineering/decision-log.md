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
