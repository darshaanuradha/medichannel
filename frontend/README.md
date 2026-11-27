# MediChannel Frontend

The frontend is a Next.js App Router application. The checked-in implementation includes shared layouts/components, role-labeled route shells, and a connected CRUD demonstration. Healthcare workflow pages are incomplete; login and registration are not connected to authentication, role routes are not server-authorized, and several dashboard values are static or placeholder content.

## Local development

From this directory, install the locked dependencies and run the development server:

```bash
npm ci
npm run dev
```

The application source is under `app/`, shared UI is under `components/`, and the shared request helper is `lib/api.ts`. Only the CRUD demonstration currently uses the helper for a backend flow. Do not infer implemented API contracts from placeholder pages.

## Available checks

```bash
npx tsc --noEmit
npm run lint
npm run build
```

These are type, lint, and build checks; no frontend unit or browser test framework is currently declared. A successful build does not verify healthcare workflows, authentication, authorization, or live API behavior.

See the repository [README](../README.md) and [engineering current state](../docs/engineering/current-state.md) for verified project status. The existing CI/CD and deployment workflow is protected; do not modify it without explicit approval.
