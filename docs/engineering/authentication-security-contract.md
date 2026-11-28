# MediChannel Authentication and Security Contract

**Status: APPROVED WITH CONDITIONS.**
**Prepared:** 27 November 2026
**Scope:** Approved architecture plus implementation-status record. Individual implementation, test, database-verification, and documentation authorizations are recorded in the decision/progress logs; no authorization here permits deployment, production configuration, or new migration execution.

The user approved the architectural direction on 27 November 2026, subject to the conditions in [Section 14](#14-approved-decisions-conditions-and-unresolved-details). Backend login/logout, lockout, public CUSTOMER registration, JWT revocation, and the Next.js BFF/cookie/CSRF flow are implemented with focused tests. Healthcare ownership/privacy and production deployment configuration remain incomplete or unverified.

## 1. Scope and authority

This contract translates the selected [assignment specification](../assignment/assignment-specification.md) and the read-only authentication assessment into a reviewable design. Assignment requirements are distinguished from implementation choices that the assignment leaves open. The decisions explicitly listed as approved in Section 14 have user approval; unresolved implementation details and the provisional WebSocket direction are not approved.

The project must remain on the existing Next.js, Spring Boot REST/WebSocket, and PostgreSQL stack. The current CI/CD, hosting, infrastructure, deployment targets, and branch workflow remain protected and out of scope.

This contract does not define business endpoint paths, unrelated environment-variable names, live issuer/audience strings, deployment URLs, database state, or actual secret values. The approved email-encryption key setting is specified in Section 12.

## 2. Current implementation status

The following are source-code findings, not claims about a running deployment or live database:

- [SecurityConfig.java](../../backend/src/main/java/com/medichannel/backend/config/SecurityConfig.java) uses stateless JWT authentication, permits login, registration, and health endpoints, restricts CRUD routes to the four canonical roles, and denies unmatched routes. CSRF, form login, and HTTP Basic remain disabled; assignment-specific ownership/privacy enforcement is not implemented.
- `AuthenticationController`/`AuthenticationService`, the `User` entity/repository, BCrypt password encoder, RS256 JWT issuer/validator, lockout, and logout revocation are present in backend source. No healthcare ownership or clinical-data authorization is implemented.
- Spring Security, WebSocket, and JWT dependencies are declared in [pom.xml](../../backend/pom.xml); dependencies alone are not runtime verification.
- Frontend login, registration, logout, session, and CSRF routes are connected through the shared BFF. Role layouts call server-side current-user verification; this is a usability gate in addition to backend route authorization, not a substitute for resource ownership enforcement.
- The browser uses same-origin `/api/v1` routes. The bounded BFF forwards approved authentication and CRUD requests server-side; the JWT is held in an HTTP-only cookie and is not returned to browser JavaScript. Production requests require an explicitly configured canonical `MEDICHANNEL_PUBLIC_ORIGIN`; Host and forwarded headers are not trusted to derive it.
- [api.ts](../../frontend/lib/api.ts) is used by the CRUD demonstration through the same-origin Next.js route handler. It does not call the backend host directly from browser code.
- [V2](../../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql) and [schema.sql](../../database/schema.sql) define a `users` table with password-hash, account-active, lock, attempt-count, and email/NIC HMAC-named fields. V2 originally uses lowercase legacy role values; V3 changes the constraint to canonical roles. Prior read-only verification recorded V1-V5 up to date on local `medichannel_dev`; other databases remain unverified. Schema names do not prove hashing, encryption, or business behavior.
- Public `POST /api/v1/auth/register` accepts only email/password and always calls the transactional `UserCreationService` with the fixed `CUSTOMER` role. The service normalizes a transient email, encrypts it for `User.email_ciphertext`, computes the matching email HMAC, hashes the password with BCrypt, enforces password complexity, and submits the entity to `UserRepository`. Focused MVC tests mock the service; prior synthetic local verification exercised database-backed registration/login. The response exposes no account fields, and `User` ciphertext, HMAC, and password-hash getters are excluded from JSON serialization.
- `AdminBootstrapRunner` is disabled unless the documented server environment flag is true. It validates environment-provided email/password and delegates to a transactional `AdminBootstrapService`, which serializes attempts with a PostgreSQL advisory lock, skips if an ADMIN exists, and otherwise uses the same user-creation service with the fixed `ADMIN` role. Focused tests passed; the runner was not executed against a database.
- The tracked [application.properties](../../backend/src/main/resources/application.properties) includes an inline database-password fallback; its value is intentionally omitted. No environment file was opened.
- Prior read-only PostgreSQL catalog queries directly verified local `medichannel_dev` on `localhost:5432`: V1–V5 were up to date and `users` had zero rows at query time. No user fields were selected. Other table contents and environments remain unverified; the schema-only dump contains no application rows. The current audit did not access a database.

Further evidence: [CorsConfig.java](../../backend/src/main/java/com/medichannel/backend/config/CorsConfig.java), [login/page.tsx](<../../frontend/app/(auth)/login/page.tsx>), and [register/page.tsx](<../../frontend/app/(auth)/register/page.tsx>).

## 3. Approved architectural direction

### Approved decisions

1. Spring Boot is the sole JWT issuer and validator.
2. Next.js Node.js route handlers are the browser-facing BFF. They receive credentials, call Spring server-to-server, set/clear the browser cookie, and forward protected requests.
3. Spring Boot remains the authorization authority. It checks the verified identity, current account state, role, resource ownership, and clinical-data policy for every protected REST operation.
4. The browser never receives the JWT in JSON, JavaScript-readable storage, or a URL.
5. Use a 15-minute JWT lifetime, RS256, and no refresh token initially.
6. Use the `__Host-medichannel_session` cookie with the approved flags specified in Section 7; require CSRF protection and Origin checks for unsafe requests.
7. Lock an account after five failed attempts for 15 minutes, with externally generic login failures.
8. Revoke tokens server-side on logout; never store raw JWTs.
9. Enforce ownership and clinical-data privacy in the backend.
10. A cookie-authenticated WebSocket handshake is **PROVISIONAL**, pending assignment-wording and routing-compatibility verification.

### Alternatives and trade-offs

| Option | Assessment |
|---|---|
| Spring issues and validates; Next BFF stores and forwards | **Approved and implemented for current HTTP routes.** Keeps token authority and policy in the backend, while the browser sees only an HTTP-only cookie. The BFF is allowlisted and validates its backend URL. |
| Next.js issues and validates | Not recommended. It would duplicate identity and authorization trust in a second runtime and risks divergent role/ownership policy. |
| Shared HMAC signing secret across Next.js and Spring | Simpler initially, but every verifier able to sign can mint tokens; secret distribution and rotation are harder. |
| Browser calls Spring directly with a bearer token | Not recommended. It exposes the token to browser JavaScript and conflicts with the required HTTP-only cookie boundary. |

The architecture above is user-approved with conditions. Existing HTTP routes and token forwarding are implemented. WebSocket token hand-off remains provisional; healthcare API contracts, key custody/rotation operations, and production runtime configuration remain unresolved or unverified.

## 4. Canonical roles and definitions

### Recommended roles

Use the assignment's four authenticated role identifiers exactly: `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`. Guest is an unauthenticated public actor, not a persisted account role.

Public registration must always create a `CUSTOMER`. Only an authorized `ADMIN` may create `DOCTOR` or `MANAGER` accounts. The first `ADMIN` is bootstrapped from environment-supplied values as required by the assignment.

### One-time first-ADMIN bootstrap

The backend bootstrap is disabled unless `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` is present in the process environment. Credentials are read only from these environment variables:

- `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL`
- `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`

The runner rejects missing credentials, invalid email input, and an invalid enable flag without logging or echoing credential values. Password complexity is enforced by the existing `UserCreationService`. A transactional PostgreSQL advisory lock serializes bootstrap attempts across backend instances; while holding the lock, the service checks whether any `ADMIN` exists and creates one only when none exists. Creation delegates to `UserCreationService` with the fixed `ADMIN` role, preserving the existing email normalization, AES-256-GCM encryption, HMAC lookup, and BCrypt hashing. Public registration remains fixed to `CUSTOMER`.

Safe operational procedure: generate a unique strong password using the operator's approved secret manager; set the three variables only in the protected environment of the intended backend instance; start the backend once; then immediately set the enable flag to `false` and remove the email/password variables from the process environment and secret store. Do not put credential values in source, application properties, command-line arguments, request bodies, shell history, logs, or documentation. If an `ADMIN` already exists, bootstrap skips creation. If enabled configuration is invalid, startup fails without creating an account. No bootstrap was run against a database as part of this implementation.

| Actor | Proposed access |
|---|---|
| Guest | Public doctor/session search, permitted availability and notices, registration, and login. No account-specific or private resource access. |
| CUSTOMER | Own profile and appointments; own permitted consultation summary, feedback, and consultation/chat participation. |
| DOCTOR | Own assigned sessions and patient lists; clinical data only for a patient and consultation the doctor is authorized to treat. |
| MANAGER | Operational session, room, reception, payment, notice, feedback, and report functions specified by the assignment. No consultation notes, prescriptions, visit reasons, or private chat. |
| ADMIN | Account administration and permitted audit/system functions. No consultation notes, prescriptions, visit reasons, or private chat. |

### Existing-role migration implications

The source schema permits `admin`, `patient`, `doctor`, and `staff`. The assignment requires `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`.

| Existing value | Possible semantic correspondence | Contract status |
|---|---|---|
| `admin` | `ADMIN` | Plausible only; the user-reported local role query had no rows at inspection time, and intended semantics are not otherwise verified. |
| `patient` | `CUSTOMER` | Plausible only; no mapping is approved. |
| `doctor` | `DOCTOR` | Plausible only; no mapping is approved. |
| `staff` | `MANAGER` | Not safe to assume; staff may represent a broader or different group. |

The user-reported local query found zero users at that inspection time; the schema-only dump contains no rows. Do not generalize this result to another time or environment, or convert values by inference. Do not map or migrate any existing role value until both actual database records and Flyway migration history for the target have been inspected through an authorized read-only process. The supplied local evidence does not approve any mapping or migration. Only after applicable evidence is reviewed may a mapping (including handling unexpected values), compatibility impact, and forward-only migration/recovery plan be proposed. Do not modify V1/V2 in place or execute a migration under this contract.

### Role decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Canonical account roles | Adopt the four assignment identifiers; treat Guest as public and unauthenticated. This aligns authorization vocabulary with requirements. | Preserve patient/staff labels and translate at a boundary; retain current lowercase role values. | Translation drift can grant or deny the wrong permissions; client labels must never determine authority. | Directly aligns with the role requirements. | Low for new code; medium/high for existing-data migration, which cannot be estimated without database evidence. |
| Existing-role conversion | Make no mapping until the owner approves it using actual-data evidence. | Adopt the plausible correspondences above; retain a compatibility translation temporarily. | Incorrect conversion can grant elevated privileges, lock users out, or misclassify staff. | Prevents silently violating role restrictions. | Medium/high, dependent on records and deployment rollout. |

## 5. Authentication lifecycle

### CUSTOMER registration

- Accept the assignment's required profile fields and validate them both in the browser and on the server.
- Fix the assigned role server-side to `CUSTOMER`; reject or ignore any client-supplied role rather than allowing elevation.
- Enforce NIC, phone, and password rules from BR-10 on the server. Use the approved encryption/HMAC design for personal identifiers; do not treat schema columns as an implementation.
- Enforce unique email/NIC through the approved keyed lookup and persistence constraints.
- Return no password hash, token, or sensitive account state.

### Login and lockout

- Look up the account using the approved email HMAC lookup. Verify passwords using BCrypt's password-verification API; do not encrypt or decrypt passwords.
- Return the same externally visible invalid-login response for unknown account, wrong password, locked account, and inactive account to reduce account enumeration. Do not disclose whether a user exists or is locked.
- **Approved threshold and duration:** five failed attempts followed by a 15-minute lockout. **Proposed implementation semantics, not separately approved:** record an absolute lock expiry; while locked, attempts do not extend the lock or expose lock status; at expiry, atomically clear the lock and failure counter before processing a new attempt; successful login also clears the counter and lock state.
- Update attempts and lock state atomically under concurrent requests. Avoid timing differences that reveal account existence; add rate limiting as defense in depth without replacing the required account lockout.
- Keep credentials, hashes, tokens, and sensitive account details out of logs, traces, and error responses.

The threshold and duration are approved. Counter-reset behavior and concurrent-attempt semantics remain implementation details requiring confirmation.

### Logout, password reset, and account lifecycle

- **Approved logout direction:** clear the browser cookie and revoke the associated token identifier server-side. Do not store raw JWTs. Revocation records expire no later than token expiry. The exact persistence mechanism remains unresolved.
- **Account deactivation:** require Spring to check current account state on protected requests or otherwise invalidate affected sessions; do not rely solely on a stale role/account-state claim.
- **ADMIN reset:** issue a temporary credential through an approved secure channel, require password change at first login, and never log or commit it. The assignment requires this for staff accounts.
- **CUSTOMER reset:** the assignment does not define a customer password-recovery flow. Do not add email/SMS reset behavior until ownership verification, channel, token expiry, single-use handling, and privacy messaging are approved.
- **Refresh tokens:** do not implement in the initial proposal. Re-authentication after short access-token expiry is simpler. If usability requires refresh, design rotation, theft detection, revocation, storage, and tests as a separate approved decision.

### First ADMIN bootstrap — approved security condition; mechanism unresolved

The first ADMIN must be created through a secure, one-time, server-side bootstrap. **Never use a hardcoded or default administrator password.** The assignment requires environment-supplied values for first-ADMIN creation, but the approved bootstrap mechanism must reconcile that requirement with one-time execution and must not expose values. Do not bootstrap again, reset, or elevate accounts after the initial ADMIN exists.

The exact trigger, environment-variable names, secret-injection process, behavior when configuration is incomplete, and concurrency controls remain unresolved. Fail safely; do not invent inputs or defaults.

### Authentication lifecycle decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Password hashing | BCrypt only, with the framework-supported encoder and an approved work factor. | Argon2 or reversible encryption are not selected; encryption is prohibited as a password substitute. | Hashing slows offline guessing; parameters must be reviewed and consistent. | Meets explicit BCrypt requirement. | Low/medium. |
| Generic login failure | Same public error for invalid, unknown, locked, and inactive accounts. | Detailed lock/account errors. | Generic response limits enumeration; monitor internal events without exposing them. | Meets one general wrong-login error. | Low. |
| Lockout | Lock after the fifth consecutive failure for 15 minutes; atomically expire/reset and do not disclose state. | Sliding lock, manual unlock, or different threshold. | Reduces guessing but enables targeted denial of service; add rate limits and safe monitoring. | Matches the stated threshold/duration; reset semantics need approval. | Medium. |
| Refresh | No refresh token initially; short-lived access token and reauthentication. | Rotating refresh token or server session. | Avoids long-lived credential theft and refresh-token state; more frequent login. | Assignment requires expiry but not refresh. | Low initially. |
| Logout | Cookie clearing plus server-side revocation keyed by a non-secret token identifier. | Cookie clearing only, or global token-version invalidation. | Cookie clearing alone does not invalidate a copied token; revocation adds storage and availability dependency. | Stronger logout behavior; assignment leaves invalidation unspecified. | Medium. |
| CUSTOMER reset | Defer self-service reset until a verified recovery channel is approved. | Email/SMS link or help-desk-only reset. | Weak recovery can bypass strong login; account enumeration and token reuse must be addressed. | Does not conflict with assignment; customer recovery is unspecified. | Low now; medium/high if added. |
| ADMIN bootstrap | **Approved condition:** secure, one-time, server-side creation; never use a hardcoded/default password. | Manual database insert or recurring startup upsert. | Prevents a permanent bootstrap backdoor and secrets in source; operational mechanism and input custody remain to be designed. | Meets the first-ADMIN requirement subject to the assignment's environment-input wording. | Medium; operational details unresolved. |

## 6. Approved JWT architecture and unresolved specification

The issuer/validator ownership, 15-minute lifetime, RS256 algorithm, and no-refresh initial policy are approved. The table distinguishes those decisions from specification details that still require confirmation. Nothing here records existing configuration.

| Property | Approved decision or unresolved proposal | Reason / alternatives / implications |
|---|---|---|
| Issuer | Spring Boot is the sole issuer. The `iss` value should be a stable, approved MediChannel identifier, not a guessed live URL. | Centralizes identity. Alternatives (Next.js issuer or external identity provider) add another trust boundary and require separate approval. |
| Audience | A specific MediChannel REST API audience; the exact identifier is deployment-independent and must be approved/configured. | Prevents token reuse by unrelated services. Do not accept a missing or unexpected audience. |
| Claims | Minimal registered claims: `iss`, `aud`, `sub`, `iat`, `exp`, and random `jti`; one canonical authenticated role claim. `sub` is an immutable internal user identifier. | Keep token small. Do not include email, NIC, name, medical data, passwords, or other unnecessary personal information. |
| Expiration | **Approved: 15-minute access-token lifetime.** Cookie lifetime must not exceed it. | Limits exposure after theft. The assignment requires expiry but gives no duration. |
| Refresh | **Approved: none initially.** | Reduces state and token-rotation complexity. Add only after a separate threat/UX decision. |
| Signing | **Approved algorithm: RS256.** The key custody and verification arrangement remain to be finalized; the private signing authority must be restricted to the approved server-side issuer. | Separates signing from verification. Algorithm must be explicitly pinned; key handling and rotation remain unresolved. |
| Key management | Inject private key/keystore using the approved secret-injection mechanism; never commit it, place it in client bundles, log it, or send it to the browser. Exact variable names and provider are TBD. | Complies with secret requirements. Key custody, backup, access, and recovery need operational approval. |
| Rotation | Include a key identifier (`kid`); sign with one active key, verify with active and prior public keys during a bounded overlap, then retire the prior key after maximum token lifetime plus clock skew. Emergency compromise requires immediate key retirement and token revocation. | Supports planned and emergency rotation. Rotation frequency and operator procedure need approval. |
| Validation | Spring allow-lists only the chosen algorithm and validates signature, `iss`, `aud`, `exp`, `iat` (including bounded clock skew), key identifier, account active/lock state, and revocation. Reject malformed, missing, expired, wrong-audience, wrong-issuer, or revoked tokens. | Prevents algorithm confusion, token substitution, and stale-account access. Do not trust decoded-but-unverified claims. |
| BFF forwarding | Next reads the HTTP-only cookie server-side and forwards the token to Spring in an authenticated server-to-server request (proposed `Authorization: Bearer` transport). It must not return the token to the browser. | Clear separation: BFF handles cookie/CSRF; Spring validates and authorizes. Route allow-listing and secure internal transport are required. |

The exact claim serialization, `iss`/`aud` strings, key format, clock-skew allowance, and forwarding contract remain unresolved. RS256 is approved, but do not infer key-management values or create configuration/endpoints from examples without a separate implementation contract.

### JWT decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Issuer/validator | Spring issues and validates; Next BFF stores and forwards. | Next.js issuer, shared identity service, or direct browser bearer-token flow. | One authorization authority and no JS-readable token; BFF must not become an open proxy. | Compatible with the required Next cookie route and backend server enforcement; issuer/forwarding are not assigned. | Medium. |
| Issuer/audience identifiers | Use a stable Spring issuer identity and a dedicated REST API audience; exact strings require approval. | Reuse a host URL or omit audience validation. | Stable identifiers avoid deployment coupling; strict audience validation prevents token substitution. | Supports signed-token validation; exact identifiers are unspecified. | Low. |
| Claims | Minimal identity, role, timing, issuer/audience, and revocation identifier only. | Rich profile claims or opaque server session. | Minimal claims reduce privacy leakage; role can become stale, so account status/revocation must be checked. | Supports authenticated roles without exceeding assignment. | Low/medium. |
| Algorithm | **Approved: RS256**, with private signing authority isolated to Spring. | HS256 shared secret or another approved asymmetric algorithm. | Pin algorithm; protect private key; manage key rotation. | Assignment requires signed token, not a specific algorithm. | Medium. |
| Key custody and rotation | Inject the private key only into Spring and rotate with key identifiers and a bounded verification overlap. | Long-lived shared secret or manual emergency-only replacement. | Limits signing authority and supports planned/emergency rotation; mishandled overlap can reject legitimate users or accept compromised keys. | Meets environment-only secret requirement; operational details are unspecified. | Medium/high operationally. |
| Lifetime | 15-minute JWT, no refresh initially. | Other bounded lifetime or refresh-token scheme. | Shortens theft window, increases reauthentication; no refresh avoids long-lived credentials. | Satisfies expiry; duration and refresh are unspecified. | Low initially. |
| Revocation | Persist revocation by random `jti` until `exp`; check on protected request. | Cookie clear only; short expiry only; per-user token version. | Immediate logout costs a DB/cache check; cookie clear alone leaves token usable until expiry. | Logout behavior is unspecified; this strengthens the session boundary. | Medium. |

## 7. Approved cookie and CSRF policy

### Approved cookie settings

| Attribute | Approved setting |
|---|---|
| Name | `__Host-medichannel_session` |
| Value | Signed JWT only; never profile or medical data. |
| `HttpOnly` | `true` |
| `Secure` | `true` |
| `SameSite` | `Lax` |
| `Path` | `/` (required by the `__Host-` prefix) |
| `Domain` | Omit; host-only cookie |
| `Max-Age` / expiry | At most 15 minutes, aligned with JWT expiry. Clear with matching name/path/security attributes at logout. |

The `__Host-` cookie name and Secure attributes are implemented and covered by focused tests. The `__Host-` prefix requires `Secure`, `Path=/`, and no `Domain`. The explicit HTTP demonstration uses non-prefixed cookie names only when the two approved demo flags are set; never use that exception with real user or patient data.

### CSRF and origin checks

- **Approved:** use CSRF protection and Origin checks for state-changing BFF operations.
- **Implemented:** a separate CSRF cookie with a random token and matching request header; comparison is timing-safe.
- Production `Origin` is compared exactly to canonical server-only `MEDICHANNEL_PUBLIC_ORIGIN`; local development compares to the request origin. Production HTTP requires both explicit demo/non-Secure flags. Missing or invalid configured origin fails closed; missing, `null`, malformed, or mismatched request origins are rejected.
- Reject state-changing requests with missing/invalid CSRF evidence or an untrusted origin. `Sec-Fetch-Site` may be defense in depth, not the sole check.
- Protect logout and any future password/account mutation operations too.
- Do not rely on SameSite alone. XSS prevention remains necessary; CSRF controls do not stop same-origin script execution.
- The Spring backend must still authenticate/authorize every request. CORS is not an authorization control.

### Local development

Local HTTP development is explicitly limited to loopback and uses non-Secure development cookie names. The temporary university HTTP demonstration is separately gated and permits only the approved backend/public origin configuration. Keep all development/demo accounts and data synthetic and separate from production. The assignment's final target remains HTTPS with Secure cookies.

### Cookie/CSRF decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Cookie identity and scope | **Approved:** `__Host-medichannel_session`, HttpOnly, Secure, SameSite=Lax, `Path=/`, no Domain. | Ordinary cookie name or parent-domain cookie. | Host prefix resists insecure/parent-domain cookie injection; same-origin hosting is needed. | Meets the required HTTP-only, Secure cookie rule. | Low. |
| CSRF and Origin | **Implemented:** double-submit CSRF and configured production Origin, with local request-origin validation. | Synchronizer token with server-side sessions; SameSite only. | Protects cookie-authenticated writes; SameSite alone is insufficient. | Meets the implemented BFF protection requirement; HTTP demo is a documented temporary exception. | Medium. |
| Local development | Explicit loopback-only HTTP with non-Secure development cookie names. | Local HTTPS with Secure cookies. | Synthetic data only; development keys remain separate from production. | Does not change the required production HTTPS/Secure target. | Low. |

## 8. Authorization matrix and enforcement

| Capability / data | Guest | CUSTOMER | DOCTOR | MANAGER | ADMIN |
|---|---:|---:|---:|---:|---:|
| Public doctor/session search and published notices | Allow | Allow | Allow | Allow | Allow |
| Register/login | Allow; registration creates CUSTOMER only | Allow login | Allow login | Allow login | Allow login |
| Own profile | Deny | Own only | Only permitted profile fields | Operational fields only where required; not clinical data | Account administration only; no clinical data |
| Appointments | Deny private records | Own only; book/cancel under rules | Assigned session/patients only | Operational appointment/reception fields only | No clinical content |
| Session administration | Deny | No management | Own assigned session actions | As assigned manager | Only if separately required; do not infer |
| Clinical notes, prescriptions, visit reasons | Deny | Own permitted records | Treating/authorized doctor only | **Deny** | **Deny** |
| Private consultation chat | Deny | Own appointment as participant | Treating doctor as participant | **Deny** | **Deny** |
| Payments, notices, feedback moderation | Deny private operations | Own permitted payment/feedback | No broader access inferred | Assignment-defined operational access | No broader access inferred |
| User lifecycle | Registration only | Own account operations only | No user administration | No user administration | Assignment-defined account administration; cannot deactivate self |
| Audit records | Deny | Deny | Deny | Deny unless explicitly permitted and non-clinical | Assignment-defined audit view; logs contain no medical payload |

Every action must be checked in Spring services using a verified principal and the target resource relationship. Do not authorize solely from a route, frontend role, request body, or user-supplied ID. Return safe `401`/`403` behavior without revealing whether another user's resource exists, consistent with the approved API error contract.

Role authorization is not resource ownership. A CUSTOMER's role does not authorize another CUSTOMER's profile or appointment; a DOCTOR's role does not authorize a patient absent a treating/assigned relationship. ADMIN privileges do not override the explicit clinical-data prohibition.

## 9. Medical-data privacy rules

1. CUSTOMER may access only the customer's own permitted clinical and appointment records.
2. DOCTOR may access only records belonging to a patient and consultation the doctor is authorized to treat.
3. MANAGER and ADMIN must never read consultation notes, prescriptions, reasons for visit, or private chat messages.
4. Enforce privacy in each REST service and each WebSocket subscription/message. Do not rely on UI hiding, route groups, database column names, or broad ADMIN status.
5. Record the required audit event for consultation-record openings and other assignment events, but never include clinical content, credentials, JWTs, or unnecessary personal data in audit records.
6. Apply assignment encryption and keyed lookup requirements only through an approved cryptographic design; fields named ciphertext/HMAC are not proof of implementation.
7. Preserve historical records using approved status transitions; do not introduce deletes or cascades that contradict the assignment.

## 10. WebSocket authentication and authorization

### Recommended cookie-compatible flow

1. The browser opens a same-origin WebSocket route, causing the browser to attach the HTTP-only session cookie automatically.
2. The approved edge/BFF route forwards the cookie securely to Spring. Spring validates the JWT during the HTTP WebSocket handshake and binds the authenticated principal to the connection.
3. STOMP `CONNECT` inherits the authenticated principal established by the handshake. Do not require JavaScript to read the JWT or place it in a query string, URL, log, or client storage.
4. If the deployment cannot provide an authenticated same-origin handshake, stop and obtain approval for an alternative (for example, a short-lived, single-use WebSocket ticket). Do not implement an unreviewed token bridge.

The exact deployment routing and whether this handshake meets the assignment's phrase “authenticate the connection with the login token” require assignment/developer confirmation. The existing hosting workflow must not be changed as part of this design.

### Per-operation checks

- **Handshake:** require valid signature, issuer, audience, expiry, active account, and non-revoked token; validate origin and secure transport.
- **STOMP CONNECT:** accept only the principal authenticated at handshake; reject any client-supplied identity/role override.
- **SUBSCRIBE:** authorize the exact resource and destination. For a private consultation, verify the CUSTOMER and treating DOCTOR relationship for that consultation.
- **SEND:** repeat role, participant, room lifecycle, payload-size, and business-state checks. A permitted subscription does not imply send permission.
- **Server publication:** target only the permitted user/session recipients; do not broadcast private content to a role-wide destination.
- **Expiry:** do not extend a connection past token expiry. Disconnect at expiry or reject each operation once expired/revoked; reconnect requires a newly authenticated cookie/token.
- **Reconnect:** use bounded backoff with jitter, repeat handshake authentication, reauthorize subscriptions, and reload current permitted state through the authorized API. Do not blindly replay a message whose outcome is unknown.
- Use WSS in production, check allowed origins, validate payloads including the 1000-character chat limit, and keep tokens/private content out of logs.

### WebSocket decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Credential transport | HTTP-only cookie on a same-origin WebSocket handshake; STOMP CONNECT inherits server-authenticated principal. | Expose JWT to JavaScript for CONNECT header; JWT in URL; short-lived single-use ticket. | Avoids token exposure; requires routing to preserve cookie safely. URL tokens leak through logs/history. | Uses the required login token without making it JS-readable; wording needs confirmation. | Medium/high due routing. |
| Authorization | Check CONNECT, every SUBSCRIBE, every SEND, and publication recipients. | Authenticate only at connect. | Per-operation checks prevent unauthorized destination/resource access. | Directly meets server-side WebSocket authorization requirement. | Medium. |
| Expiry/reconnect | Disconnect or reject on expiry/revocation; reauthenticate and reauthorize on reconnect. | Keep socket alive after expiry or trust prior subscriptions. | Prevents stale authorization. | Meets authentication/reconnect requirements. | Medium. |

## 11. Minimum database design implications

No SQL or migration is generated by this contract. The following are minimum **potential** changes, conditional on approval and actual-schema verification:

**Assignment-driven design clarifications recorded 28 November 2026 (documentation only):** future schema design must allow `sessions.room_id` to be NULL for ONLINE and require a physical room for PHYSICAL; BR-04 active appointment statuses are `BOOKED`, `ARRIVED`, and `IN_CONSULTATION`, with `COMPLETED`, `CANCELLED`, and `NO_SHOW` terminal; online appointments follow `BOOKED` → `IN_CONSULTATION` → `COMPLETED`, may become `NO_SHOW` under applicable session rules, and cancel under BR-07. Do not introduce `CONFIRMED`. These decisions do not alter the current schema or approve a migration.

1. **Canonical role constraint:** replace the current role vocabulary only after actual data is inventoried and mapping is approved. Do not assume the `patient`/`staff` correspondences.
2. **Timed lockout:** add a persisted lock-expiry instant (for example, a `locked_until` timestamp) or another approved mechanism that can reliably implement the exact 15-minute policy. Existing `locked` and `failed_login_attempts` fields alone do not record expiry.
3. **Forced password change:** add a persistent flag/state if the existing schema has no equivalent, to enforce the assignment's temporary staff password change at first login.
4. **Logout revocation:** if immediate logout is approved, store revocation identifiers and expiry (not raw bearer tokens), or choose another approved session-revocation mechanism. Clean expired rows safely.
5. **Bootstrap and account uniqueness:** verify existing constraints are sufficient for unique accounts and concurrent first-admin bootstrap. Existing `email_hmac` uniqueness is schema evidence only; application HMAC behavior is not implemented.
6. **Authentication audit:** verify existing audit-log fields can represent login success/failure, account changes, actor, time, and IP without medical data. Add only approved missing fields and retention policy.

No refresh-token table is proposed while refresh is deferred. Do not claim a migration has run because a migration file exists. Migration impact, rollout, recovery, and explicit approval are prerequisites to execution.

### Database decision evaluation

| Decision | Recommendation and reason | Alternatives | Security implications | Assignment compliance | Complexity |
|---|---|---|---|---|---|
| Role constraint | Reconcile to approved canonical roles only after a read-only role/data inventory and approved mapping. | Retain legacy role strings and translate in application code. | An incorrect migration can elevate or misclassify accounts; duplicate mappings can create inconsistent authorization. | Required to represent the four assignment account roles. | Medium/high; actual data and rollout are unknown. |
| Lock expiry | Persist an explicit expiry instant or an equally reliable approved mechanism. | Derive expiry from a timestamped login-attempt log or unlock manually. | Explicit expiry enables exact enforcement and avoids indefinite locks; concurrent updates must be atomic. | Required to implement the 15-minute lockout accurately. | Medium. |
| Forced password change | Persist a state that prevents staff use of protected workflows until a temporary password is changed. | Infer from password age or manage outside the application. | A temporary credential must not remain usable indefinitely. | Required for ADMIN-reset staff passwords. | Low/medium. |
| Logout revocation | Store a non-secret token identifier and expiry if immediate logout is approved. | Cookie clearing and short expiry only. | Revocation requires a check on protected requests and safe expiry cleanup; never store the raw JWT. | Logout invalidation is unspecified; provides stronger logout semantics. | Medium. |
| Authentication audit | Reuse the existing audit model only if its fields, immutability, and retention meet the assignment; otherwise propose a reviewed additive change. | Separate auth audit table or external audit sink. | Audit must not contain credentials or clinical payloads and must resist unauthorized modification. | Supports required login/account audit events. | Medium; inspect schema and retention first. |

## 12. Security controls

- BCrypt password hashes; never log, return, or reversibly encrypt passwords.
- AES-256-GCM with a fresh random 12-byte nonce and 128-bit tag. The approved email-encryption key is a Base64-encoded 32-byte value from `medichannel.security.email-encryption.key` / `MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY`. The versioned `v1:<base64-nonce>:<base64-ciphertext-and-tag>` envelope authenticates its `v1:` header as additional authenticated data. The public registration endpoint invokes the transactional `UserCreationService`, and both have focused tests. MVC tests mock the service, so no database-backed write was tested; this does not establish that current database fields or existing accounts are encrypted. HMAC-SHA256 lookup remains separate.
- Signed, expiring JWT with algorithm allow-list, strict issuer/audience/signature/time validation, key rotation, minimal claims, and revocation check.
- HTTP-only Secure cookie, host-only scope, CSRF token, and origin validation.
- Backend authorization on every REST resource and every WebSocket subscription/message; explicit ownership and clinical-data denial.
- Generic authentication failure; race-safe lockout; rate limiting as defense in depth.
- Safe errors and logs; no credentials, token values, stack traces, or clinical payloads.
- Server-side validation and parameterized/JPA data access.
- HTTPS/WSS in production; do not change deployment to achieve this without approval.
- Secret injection only; never record secret values in documentation or Git.

The implemented filter chain protects current authentication and CRUD routes and denies unmatched paths. It does not yet enforce domain ownership or clinical-data privacy because no healthcare endpoints exist. The email-encryption/password/JWT foundations are partial and must not be treated as full field-level assignment compliance.

## 13. Testing and acceptance criteria

Focused authentication, BFF, cookie/CSRF/Origin, AES-256-GCM email, HMAC, JWT, lockout, and revocation tests have been executed. Prior backend `clean verify` passed 148 tests; current frontend `npm test` passed 68 tests across three files. Synthetic local registration/login/me/logout/revocation was also recorded. These results do not prove assignment domain workflows, WebSocket security, browser flows, encryption of all required fields, or concurrency behavior. The assignment's 30-case documented result matrix is absent. The following remain future acceptance criteria and must not be reported as passed until run:

### Account and login

- Registration creates CUSTOMER only; server rejects role escalation and invalid profile fields.
- Duplicate email/NIC handling uses approved keyed lookup and gives safe errors.
- BCrypt verifies correct credentials; no plaintext is stored, returned, or logged.
- Unknown user, wrong password, locked, and inactive accounts receive the approved generic response.
- Failures 1–4 do not lock; the fifth locks for exactly 15 minutes; expiry and counter reset work at exact boundaries.
- Concurrent failure attempts do not bypass or extend lockout inconsistently; lockout does not disclose account state.
- First-ADMIN bootstrap unit tests cover disabled-by-default behavior, missing/invalid environment configuration, creation through the existing encrypted/HMAC/BCrypt service, sequential idempotency, advisory-lock invocation, and absence of credential values in captured output. PostgreSQL multi-instance concurrency and an actual startup/bootstrap remain unverified. ADMIN-only staff creation, self-deactivation denial, and temporary-password change remain future tests.

### JWT, cookie, BFF, and CSRF

- Valid, malformed, tampered, expired, wrong-issuer, wrong-audience, revoked, and unsupported-algorithm tokens are rejected/accepted as specified.
- Key rotation verifies active and overlap keys and rejects retired keys after the approved overlap.
- Cookie is HttpOnly, Secure, SameSite as approved, host-only, correct path, and expires no later than the token.
- Token is absent from JSON, URLs, browser storage, logs, and client-readable state.
- BFF forwards only approved requests; the browser cannot turn it into an arbitrary proxy.
- Unsafe methods reject absent/invalid CSRF evidence and untrusted origins; safe reads follow the approved policy.
- Logout clears the cookie and revokes the token; deactivation invalidates access within the approved bound.

### Authorization, privacy, and audit

- Test every role against representative allowed and denied REST resources.
- CUSTOMER cannot read or alter another CUSTOMER's profile, appointment, consultation, or chat.
- DOCTOR cannot access patients/consultations outside assigned treatment.
- MANAGER and ADMIN receive no notes, prescriptions, reasons for visit, or chat through any REST or report path.
- Audit events cover required actions without personal/medical payload; normal APIs cannot edit/delete immutable audit records.
- Logs/errors contain no credential, token, stack trace, or clinical data using synthetic marker assertions.

### WebSocket and database

- Invalid/expired/revoked handshake rejected; wrong origin rejected.
- CONNECT identity cannot be overridden; unauthorized subscriptions and sends fail.
- Only the consultation customer and treating doctor can access private chat; MANAGER/ADMIN are denied.
- Expired sockets disconnect/reject; reconnect reauthenticates and reauthorizes; duplicate/unknown message handling is safe.
- Chat payload boundary is accepted at 1000 and rejected at 1001 characters.
- Disposable-database tests verify approved constraints, role mapping behavior, lock expiry, revocation expiry, bootstrap race handling, and migration rollback/recovery plan.

Record setup, action, expected result, actual result, execution method, and pass/fail/blocked/not-run. These cases contribute to, but do not replace, the assignment's 30+ documented test cases across the whole system.

## 14. Approved decisions, conditions, and unresolved details

### Approved architectural decisions — 27 November 2026

The user approved:

1. Canonical roles `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`; Guest is unauthenticated.
2. Spring Boot JWT issuance and validation, with the Next.js Node.js BFF boundary described in Section 3.
3. A 15-minute JWT lifetime, RS256, and no refresh token initially.
4. The `__Host-medichannel_session` cookie with HttpOnly, Secure, SameSite=Lax, Path `/`, no Domain, and lifetime aligned to the token as specified in Section 7.
5. CSRF protection and Origin checks.
6. Five failed login attempts followed by a 15-minute lockout.
7. Server-side logout revocation.
8. Strict backend ownership authorization and clinical-data restrictions.
9. Cookie-authenticated WebSocket handshake as a **PROVISIONAL** direction only.

Approval is limited to these architectural decisions. It does not approve an implementation, schema change, migration, database operation, environment change, or deployment action.

### Approved email-encryption design — 28 November 2026

The user approved AES-256-GCM for the email-encryption foundation with exactly 32 bytes of Base64-decoded key material, a new cryptographically random 12-byte nonce per encryption, and a 128-bit authentication tag. The key is supplied through `medichannel.security.email-encryption.key` or `MEDICCHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY`; the versioned Base64 envelope is `v1:<base64-nonce>:<base64-ciphertext-and-tag>`, with the `v1:` header authenticated as additional authenticated data. The standalone Java service and focused tests are implemented. No entity/persistence integration has been performed; this does not establish that email or any other database field is encrypted.

### Mandatory approval conditions

1. **Roles/database:** Do not map or migrate existing database role values until actual database records **and** Flyway migration history have been inspected through an authorized process. Do not assume any role mapping.
2. **First ADMIN:** Use a secure, one-time, server-side bootstrap. Never use a hardcoded or default administrator password. Bootstrap inputs and exact mechanism remain unspecified and must not be invented.
3. **WebSocket:** Cookie-authenticated handshake remains provisional until the assignment wording and existing deployment/routing compatibility have been verified. Do not change protected hosting or routing to force compatibility.

### Unresolved implementation details

- Key format/custody/rotation operations, clock-skew allowance, and future API contracts.
- WebSocket token hand-off and event destinations.
- Lockout counter reset/concurrency semantics beyond the approved five-failure/15-minute threshold.
- Exact revocation persistence mechanism and retention/cleanup.
- Runtime secret-injection path for first-ADMIN credentials; bootstrap flag and environment-variable names, missing-input behavior, and database advisory-lock handling are implemented, but actual bootstrap execution remains unverified.
- Actual records and Flyway state in other environments, legacy-value compatibility there, and audit-schema suitability.
- Whether a cookie-authenticated WebSocket handshake satisfies the assignment wording and is compatible with current routing; if not, an alternative requires approval.
- Customer self-service password recovery and any additional limits on audit visibility.

### Decisions requiring assignment/instructor clarification

- The brief says “four roles” while listing Guest plus four authenticated roles. This contract treats Guest as public.
- Confirm that cookie-authenticated WebSocket handshake satisfies “authenticate the connection with the login token” while the token remains HTTP-only and unavailable to browser JavaScript. Until verified, this decision remains provisional.
- Confirm whether customer self-service password recovery is required; the brief specifies only ADMIN staff-password reset.
- Confirm any further limits on ADMIN/manager audit visibility while preserving the explicit clinical-data prohibition.

### Decisions requiring database/environment verification

- Local `medichannel_dev` account count and V1–V5 Flyway/schema state were directly verified read-only. This does not approve any role mapping or migration, and does not establish data in other tables or environments. Inspect the exact target before any future role mapping/migration.
- No actual data mapping (`patient` to CUSTOMER, `staff` to MANAGER, or otherwise) is approved.
- The bootstrap environment-variable names and safe procedure are documented, but the runtime secret-injection source and key custody/rotation process are not verified.
- Production frontend/API runtime injection, public proxy routing, WSS routing, TLS termination, and backend reachability remain unverified.
- Confirm whether the existing audit schema can meet the required authentication events and retention controls.

## 15. Ordered remaining implementation plan

The HTTP authentication/BFF foundation is implemented. Remaining work below depends on approved contracts and separate authorization for source, schema, or deployment changes. Do not invent endpoint paths or perform migration/deployment work without approval.

| Order | Objective and likely files | Dependencies and steps | Required tests and acceptance | Security/approval gate |
|---|---|---|---|---|
| 0. Resolve external and API/schema gates | This document; `decision-log.md`; `implementation-roadmap.md`; assignment specification | Resolve the group/commit expectation and Section 15 versus protected-workflow conflict; approve the first domain resource's API and persistence contract. | Record decisions; do not claim implementation. | Keep assignment sources and CI/CD unchanged; ask for explicit approval before application/schema/deployment changes. |
| 1. Verify any future target database | Migration source, approved target-specific read-only evidence | Local V1-V5 was previously verified. Before role mapping or migration work elsewhere, inspect that exact target's rows/history through an authorized process and assess compatibility. | Read-only compatibility evidence; disposable database tests only after any migration is approved. | No live database access or migration execution without explicit approval. |
| 2. Complete account lifecycle | Existing auth/controller/service/config and tests; additional files only after contract approval | Add the missing staff account administration, deactivation enforcement, forced password change, and NIC/phone requirements. | Role matrix, profile validation, deactivation, password-change, persistence, lockout concurrency, safe log/error tests. | Synthetic data only; never weaken JWT/CSRF/authorization. |
| 3. Implement backend ownership/privacy before domain reads | `SecurityConfig.java`, approved controllers/services/repositories/DTOs, authorization tests | Select the first approved resource; enforce verified principal, ownership, treating-doctor access, and clinical-data denial in Spring services. | Anonymous/wrong-role/wrong-owner tests; MANAGER/ADMIN clinical-data denial; correct 401/403/404 contract. | Do not expose clinical endpoints before denial tests pass; do not invent routes or fields. |
| 4. Build session/booking vertical slice | Approved session/appointment entity/repository/service/controller/DTOs and focused tests | Resolve room/status/history schema conflicts first; implement BR-01..BR-11 and concurrency-safe, non-reusing allocation. | Range/cutoff/timezone/transition tests; concurrent last-slot; capacity; number non-reuse; owner and history tests. | Migration proposal requires impact/rollout/recovery review and separate approval; never edit existing migrations. |
| 5. Connect healthcare frontend workflows | Approved App Router pages, shared API/BFF paths, form and browser tests | Keep role naming and API payloads aligned to approved contracts; add validation and loading/error/empty states. | Role-by-role browser flows, direct route access, field errors, responsive layouts. | Frontend guards remain usability-only; server authorization remains authoritative. |
| 6. Implement secured STOMP/realtime | Spring STOMP configuration/interceptors, approved client/routing, tests | Finalize token hand-off and event contracts; authorize connect, every subscription/message, participant privacy, expiry, and reconnect. | Wrong-role/owner/destination, 1000/1001-character boundary, reconnect and WSS tests. | Confirm assignment interpretation and routing before source changes; do not alter protected hosting/CI/CD. |
| 7. Complete evidence and delivery | Test-case report, README/runbook, assignment report/slides/recording | Record actual setup/action/expected/actual/result for >=30 cases, including all critical categories. | Review pass/fail/blocked/not-run classifications and ensure no case is reported passed without execution. | Synthetic data only; do not publish secrets or unverified deployment URLs. |

Progress must reflect only implemented and actually tested work. Current authentication tests and local smoke evidence do not complete or verify healthcare workflows, full-field encryption, WebSocket security, production deployment, or assignment compliance.
