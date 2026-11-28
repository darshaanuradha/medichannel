# MediChannel Frontend

The frontend is a Next.js App Router application. It contains role-labeled route shells, a connected CRUD demonstration, and server-side authentication route handlers. Healthcare workflow pages remain incomplete; dashboard values are static or placeholder content.

## Local development

From this directory, install the locked dependencies and run the development server:

```bash
npm ci
npm run dev
```

For local authentication forwarding, copy [`.env.example`](./.env.example) to `.env.local` and keep the placeholder file free of secrets. `MEDICHANNEL_BACKEND_URL` is server-only; the example points to `http://localhost:8080/api/v1`. `MEDICHANNEL_PUBLIC_ORIGIN` is not required locally; development compares against the request URL origin. `AUTH_COOKIE_SECURE=false` is appropriate for local HTTP development, and `MEDICHANNEL_DEMO_HTTP` must remain false locally. The browser authentication cookie and CSRF token are handled by the Next.js route handlers; do not expose JWT or private-key values to browser code.

Do not use the legacy [`.env.local.example`](./.env.local.example); it still names `NEXT_PUBLIC_API_URL`, which is not read by the BFF and would expose configuration to browser builds.

### Temporary university HTTP demonstration

The approved temporary demonstration uses the frontend at `http://18.140.113.216` and the private backend at `http://172.31.10.5:8080`. Configure the frontend Node.js service at runtime with these server-only values. For systemd, keep them in `/etc/medichannel/frontend.env` outside the replaceable standalone deployment directory and reference that file with `EnvironmentFile=/etc/medichannel/frontend.env`:

```text
MEDICHANNEL_BACKEND_URL=http://172.31.10.5:8080/api/v1
MEDICHANNEL_PUBLIC_ORIGIN=http://18.140.113.216
MEDICHANNEL_DEMO_HTTP=true
AUTH_COOKIE_SECURE=false
```

Production defaults to Secure cookies and requires `MEDICHANNEL_PUBLIC_ORIGIN` to be set to the canonical, browser-visible origin. Origin validation does not derive trust from proxy headers. The application rejects the HTTP backend unless both explicit demo settings are present and the backend URL exactly matches the approved address; in that mode, the public origin must use HTTP. Otherwise the configured public origin must use HTTPS. This is a temporary university demonstration exception: HTTP does not protect passwords or session tokens in transit. Use synthetic accounts and data only. Restore HTTPS with Secure cookies before handling any real user or patient data.

The application source is under `app/`, shared UI is under `components/`, and authentication helpers are under `lib/`. Only the CRUD demonstration and authentication flows are wired to backend APIs. Do not infer implemented API contracts from placeholder pages.

## Available checks

```bash
npm test
npx tsc --noEmit
npm run lint
npm run build
```

`npm test` runs focused mocked tests for the BFF and authentication routes. Type, lint, and build checks do not verify deployment routing or live API behavior.

See the repository [README](../README.md) and [engineering current state](../docs/engineering/current-state.md) for verified project status. The existing CI/CD and deployment workflow is protected; do not modify it without explicit approval.
