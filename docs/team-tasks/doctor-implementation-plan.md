# MediChannel DOCTOR Implementation Plan

**Owner:** Developer 2
**Source contract:** [doctor-task-contracts.md](doctor-task-contracts.md)
**Branch:** `doctor`

This plan sets the order of DOCTOR tasks, one task per day, with one commit per completed step. Each step is started only when its approvals exist. No API paths, DTO names, STOMP destinations or migrations are invented here.

## Approval gates

| Gate | Needed for | Status in repository |
|---|---|---|
| TL-01 cross-module API and business contract | DR-01 to DR-04 | Not recorded as approved (BLOCKED in master allocation) |
| TL-03 schema and migration readiness | DR-02, DR-03, DR-04, DR-07 | Not recorded as approved |
| TL-05 STOMP and realtime contract | DR-02 queue events, DR-04 chat | Not recorded as approved |
| TL-02 encryption and privacy foundation | DR-04 clinical data | Partially implemented (see [decision-log.md](../engineering/decision-log.md)) |
| MN-01 / MN-02 session data | DR-01, DR-02 | Owned by Manager developer; not confirmed |

## Day-by-day order

| Day | Task | Commit scope | Blocked by |
|---|---|---|---|
| 1 | Plan and blocker record (this file) | Docs only | None |
| 2 | DR-03 booking allocation design note | Docs only, after TL-01 and TL-03 approval | TL-01, TL-03 |
| 3 | DR-03 backend booking service and tests | Backend code and tests, after approval | Day 2 approval |
| 4 | DR-01 doctor schedule and patient-list API | Backend code and tests | TL-01, TL-02, MN-02 |
| 5 | DR-01 doctor appointment and patient pages | Frontend, after TL-04 | Day 4 API |
| 6 | DR-02 queue and state actions | Backend and frontend | TL-01, TL-03, TL-05, DR-03 |
| 7 | DR-04 consultation and private chat | Backend, frontend, realtime | TL-02, TL-05, DR-02, DR-03 |
| 8 | DR-05 remaining doctor workflow pages | Frontend | DR-01 to DR-04 |
| 9 | DR-06 domain and role-privacy tests | Tests | DR-01 to DR-05 |
| 10 | DR-07 fixtures and DR-08 role documentation | Docs and fixtures | TL-03 |

## Current status

- Day 1: this document. No code changed.
- Day 2 onward: waiting for approvals of TL-01 and TL-03. Each day's commit happens only after that day's work is finished and verified.

## Rules for each step

- One task per day, one or more commits for that task.
- Commit messages in English, imperative, and explain the purpose.
- Stage files by explicit path. Do not include unrelated working-tree changes such as `backend/mvnw` or `frontend/AGENTS.md`.
- Run the project checks for the changed area before each commit.
- Do not edit V1 to V5 migrations, CI/CD, hosting or infrastructure.
