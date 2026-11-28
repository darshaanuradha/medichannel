# MediChannel Frontend

The frontend is a Next.js App Router application. It contains role-labeled route shells, a connected CRUD demonstration, and server-side authentication route handlers. Healthcare workflow pages remain incomplete; dashboard values are static or placeholder content.

## Local development

From this directory, install the locked dependencies and run the development server:

```bash
npm ci
npm run dev
```

For local authentication forwarding, copy [`.env.local.example`](./.env.local.example) to `.env.local` and keep the placeholder file free of secrets. The example uses the local Spring API base at `http://localhost:8080/api/v1`. The browser authentication cookie and CSRF token are handled by the Next.js route handlers; do not expose JWT or private-key values to browser code.

The application source is under `app/`, shared UI is under `components/`, and authentication helpers are under `lib/`. Only the CRUD demonstration and authentication flows are wired to backend APIs. Do not infer implemented API contracts from placeholder pages.

## Available checks

```bash
npx tsc --noEmit
npm run lint
npm run build
```

These are type, lint, and build checks; no frontend unit or browser test framework is currently declared. A successful build does not verify healthcare workflows, authentication, authorization, or live API behavior.

See the repository [README](../README.md) and [engineering current state](../docs/engineering/current-state.md) for verified project status. The existing CI/CD and deployment workflow is protected; do not modify it without explicit approval.
