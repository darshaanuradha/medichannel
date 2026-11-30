# Deployment Overview

**Status:** Documentation of repository configuration and the selected assignment target; not evidence that a live deployment is available.

This document keeps production/demo deployment information separate from [local developer onboarding](./team-onboarding.md). The GitHub Actions workflow, AWS/EC2 hosting, systemd, Nginx, server settings, and deployment secrets are protected. Do not modify or access them without explicit authorization.

## Assignment target and existing workflow

The user selected Section 15 of the populated [assignment specification](./assignment/assignment-specification.md): PostgreSQL on Neon or Supabase, Spring API/WebSockets on three AWS EC2 servers, and the Next.js frontend on Vercel. The assignment's DEP-002 row and original [DOCX brief](./IT404050%20Assignment%202%20-%20MediChannel%20Brief.docx) conflict by naming Render/Railway for the API. The selected Section 15 decision is recorded in the engineering decision log; neither assignment source was changed.

The checked-in [CI workflow](../.github/workflows/ci.yml) is different: it builds and deploys backend/frontend artifacts to AWS hosts after successful jobs on a push to `main`. It does not provision PostgreSQL or deploy the frontend to Vercel. It triggers on `develop` and `main`, while the development branch documented by the team is `dev`; the branch mismatch requires maintainer review. The workflow is read-only for this task.

Live provider status, URLs, routing/proxy behavior, database connectivity, TLS/WSS, and recent deployment success are unverified. Do not claim that the assignment target is deployed or replace the existing workflow.

## Temporary HTTP demonstration configuration already documented

The frontend README previously documented a temporary university demonstration using:

- Frontend browser URL: `http://18.140.113.216`
- Private backend URL: `http://172.31.10.5:8080`
- Frontend service environment file: `/etc/medichannel/frontend.env`
- systemd `EnvironmentFile=/etc/medichannel/frontend.env`

The existing server-only frontend settings for that demonstration are:

```text
MEDICHANNEL_BACKEND_URL=http://172.31.10.5:8080/api/v1
MEDICHANNEL_PUBLIC_ORIGIN=http://18.140.113.216
MEDICHANNEL_DEMO_HTTP=true
AUTH_COOKIE_SECURE=false
```

Keep runtime settings in `/etc/medichannel/frontend.env`, outside the replaceable standalone deployment directory. The application source requires both explicit demo settings and the approved backend URL for this exception; the public origin must use HTTP in that mode. Outside the exception, the backend URL must use HTTPS. Production requires `MEDICHANNEL_PUBLIC_ORIGIN` to be set to the canonical browser-visible origin; it is not derived from Host or forwarded headers, and cookies default to Secure.

HTTP does not protect passwords or session tokens in transit. Use synthetic accounts and data only; never use real patient information. HTTPS with Secure cookies remains required for production use with real users or data. The live service configuration was not inspected or changed as part of this documentation task.

## Existing deployment references and limits

- The existing [AWS EC2 SSH connection guide](./SSH%20Connection%20Guide%20%E2%80%93%20AWS%20EC2%20%28Windows%20PowerShell%29.docx) is preserved. Its contents were not revalidated in this task.
- The protected workflow still supplies the obsolete, unused `NEXT_PUBLIC_API_URL=/api/v1` build value; it was not changed.
- No checked-in Nginx or systemd configuration was identified as part of this documentation update. The systemd environment-file path above is existing README documentation, not proof of the live service configuration.
- The workflow and deployment instructions are not a substitute for verifying the live frontend/API URLs, same-origin routing or approved CORS, database connectivity, HTTPS/WSS, and WebSocket behavior.
- Do not change AWS hosts, Nginx, systemd, deployment secrets, environment variables, CI/CD, or infrastructure without explicit approval and an impact/risk/rollback plan.
