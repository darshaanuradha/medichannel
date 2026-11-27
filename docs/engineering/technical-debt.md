# MediChannel Technical Debt

## Scope and confidence

This register records issues supported by the source and CI configuration reviewed on 2026-11-27. Production host configuration and live service behavior were not inspected. No credentials or environment-file contents are included.

## Security risks

### Critical: API requests are not authenticated

`SecurityConfig.securityFilterChain` disables form login and HTTP Basic and configures every request as permitted. No application authentication flow was found. The CRUD API includes write operations, so any reachable deployment using this configuration does not have an application-level identity requirement for those operations.

**Dependency to resolve:** Decide and implement the authentication model, credential verification, session/token lifecycle, and endpoint access policy before exposing protected healthcare functions.

### Critical: No backend role or ownership enforcement

No server-side role annotations, authorization rules, or ownership checks were found. Role-specific frontend paths are only presentation structure.

**Risk:** UI navigation cannot prevent direct API access or distinguish patient, doctor, staff, and administrator permissions.

**Dependency to resolve:** Define an endpoint/action access matrix and enforce roles and resource ownership in backend code. Confirm the intended policy against the product requirements before implementation.

### High: CSRF is disabled in the current filter chain

CSRF protection is explicitly disabled. No authentication is implemented today, so the practical session-CSRF implications depend on the future authentication design. If browser cookies are used for authentication, CSRF policy must be revisited rather than carrying this setting forward by default.

### High: CORS is local-development-specific

The backend allows the local frontend origin. The production frontend is configured to call a relative API path, which implies same-origin routing. If production instead calls the backend directly from a different origin, the current CORS configuration does not establish that access.

### High: Encryption is described by schema, not implemented in the reviewed application

The database includes fields named for ciphertext and deterministic hashes, and the README describes encryption goals. No corresponding Java encryption, decryption, or keyed-hash implementation was found. Do not treat the column names or documentation as evidence that personal or medical values are encrypted.

### High: Database schema contains sensitive-domain concepts without API authorization

The database design includes accounts, patient details, consultation records, chat messages, and audit data. Those tables do not currently have corresponding domain APIs, but future implementation must not expose them before authentication, authorization, privacy, and audit requirements are enforced.

## Testing gaps

### High: Backend test coverage is only a context-load test

The only backend test found checks that the Spring application context loads. No tests cover the CRUD HTTP behavior, security policy, appointment rules, schema behavior, or domain workflows.

### High: No frontend unit or end-to-end tests found

Frontend CI runs TypeScript checking, lint, and a production build. No frontend unit or browser-flow test files were found. Login, registration, and the role-based user journeys therefore have no automated behavior checks.

### Medium: CI health checks do not prove feature behavior

Deployment checks the root frontend route and backend health/database-health routes. It does not exercise CRUD or healthcare workflows, authentication, role restrictions, or browser-to-API behavior through production routing.

## Deployment uncertainties

### High: Production API routing is assumed, not defined in the repository

The frontend is built with a relative `/api/v1` API base, and CI probes that API path on the frontend host. The reviewed frontend configuration and workflow do not define a proxy or rewrite that routes this path to the separately deployed backend.

**Unverified assumption:** A host-level reverse proxy or equivalent external router provides this mapping.

### Medium: Host prerequisites are external

The workflow deploys frontend and backend artifacts to existing hosts and restarts existing services. It does not provision PostgreSQL, define the host service units, or configure the API routing layer. The README documents a three-tier host layout, but the current deployed state was not verified.

### Medium: CI smoke checks use HTTP

The public health probes in the workflow use HTTP. They do not verify HTTPS behavior or establish whether TLS is terminated by an external service.

## Architectural inconsistencies

### Database model is ahead of application model

The migrations define 14 MediChannel domain tables, while the Java JPA model found in source contains only `CrudTestRecord`. Schema presence should not be confused with working domain persistence.

### Feature documentation is ahead of implementation

The README describes authentication, appointments, roles, WebSockets, and other features as intended system capabilities. The current source implements only health checks and CRUD demonstration behavior. Project documentation should continue to label planned capabilities as planned.

### WebSocket dependency is not a WebSocket implementation

The backend declares WebSocket dependencies, but no message broker configuration, message handler, authentication handshake, or frontend socket client was found.

### Production communication setup is incomplete in source control

The workflow assumes a frontend-host `/api/v1` route to the backend, but the repository does not define the routing component. This makes the production communication contract hard to reproduce and verify from source alone.

## Prioritization

Address authentication and server-side authorization before implementing protected healthcare APIs. In parallel, make production API routing reproducible. Then implement domain workflows with tests at the service/API boundaries, followed by frontend flow tests and deployment smoke coverage.