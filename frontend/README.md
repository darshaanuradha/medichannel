# MediChannel Frontend

The frontend is a Next.js App Router application. It contains connected login, registration, and CRUD demonstration routes, plus role-labeled route shells. Healthcare workflow pages remain incomplete and some dashboard values are static/placeholders.

## Local development

Next.js loads environment files from the frontend project directory. The tracked [`.env.example`](./.env.example) is the local template. From the repository root:

```powershell
Set-Location .\frontend
if (-not (Test-Path .env.local)) { Copy-Item .env.example .env.local }
npm ci
npm run dev
```

Do not overwrite an existing `.env.local`. The local template supplies `MEDICHANNEL_BACKEND_URL`, `MEDICHANNEL_DEMO_HTTP=false`, and `AUTH_COOKIE_SECURE=false`. The development server defaults to port 3000. `MEDICHANNEL_PUBLIC_ORIGIN` is not required for ordinary local HTTP development.

Backend secrets, database credentials, encryption keys, JWT keys, and bootstrap passwords must never be placed in frontend configuration or `NEXT_PUBLIC_*` variables. See the [local secrets guide](../docs/local-development-secrets.md) for variable ownership and the [Windows onboarding guide](../docs/team-onboarding.md) for the complete setup sequence.

## Current behavior and accounts

Authentication route handlers use the server-side BFF to forward implemented requests to Spring Boot. Public registration creates `CUSTOMER` accounts. `DOCTOR` and `MANAGER` accounts require authorized maintainer provisioning; no frontend or backend account-management feature for those roles is documented as implemented.

The browser-facing API routes are same-origin Next.js handlers. Do not invent healthcare API endpoints from placeholder pages or database tables. Production/demo configuration is maintained separately in the [deployment overview](../docs/deployment-overview.md); this README is for local development.

## Available checks

Run from `frontend/`:

```powershell
npm test
npx tsc --noEmit
npm run lint
npm run build
```

The tests are focused and mocked. Type, lint, and build checks do not verify live backend behavior or complete assignment workflows.
