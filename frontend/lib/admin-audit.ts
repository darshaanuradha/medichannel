/*
 * AD-04 (proposed — pending TL-01 approval of filters): audit-log query validation, shared by the
 * BFF route and the audit page. The query is rebuilt from validated values only.
 */

export const AUDIT_ACTIONS = [
  "STAFF_ACCOUNT_CREATED",
  "STAFF_ACCOUNT_ACTIVATED",
  "STAFF_ACTIVATION_CODE_REISSUED",
  "ACCOUNT_ACTIVATED",
  "ACCOUNT_DEACTIVATED",
  "STAFF_PASSWORD_RESET",
  "FIRST_LOGIN_PASSWORD_CHANGED",
] as const;

export type AuditAction = (typeof AUDIT_ACTIONS)[number];

const ACTIONS = new Set<string>(AUDIT_ACTIONS);
const ID = /^[1-9]\d{0,18}$/;
// ISO-8601 instant with an explicit offset, e.g. 2026-12-05T00:00:00Z or ...+05:30.
const INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d{1,9})?)?(?:Z|[+-]\d{2}:\d{2})$/;

export function auditQuery(params: URLSearchParams): URLSearchParams | null {
  const allowed = new Set(["page", "size", "action", "actorId", "targetType", "targetId", "from", "to"]);
  for (const key of params.keys()) {
    if (!allowed.has(key) || params.getAll(key).length > 1) {
      return null;
    }
  }

  const query = new URLSearchParams();
  const page = params.get("page");
  const size = params.get("size");
  if (page !== null) {
    if (!/^\d{1,6}$/.test(page)) return null;
    query.set("page", String(Number(page)));
  }
  if (size !== null) {
    if (!/^\d{1,3}$/.test(size) || Number(size) < 1 || Number(size) > 100) return null;
    query.set("size", String(Number(size)));
  }

  const action = params.get("action");
  if (action !== null) {
    if (!ACTIONS.has(action)) return null;
    query.set("action", action);
  }
  const targetType = params.get("targetType");
  if (targetType !== null) {
    if (targetType !== "USER") return null;
    query.set("targetType", targetType);
  }
  for (const key of ["actorId", "targetId"]) {
    const value = params.get(key);
    if (value !== null) {
      if (!ID.test(value)) return null;
      query.set(key, value);
    }
  }

  let from: number | null = null;
  let to: number | null = null;
  for (const key of ["from", "to"] as const) {
    const value = params.get(key);
    if (value !== null) {
      const time = Date.parse(value);
      if (!INSTANT.test(value) || Number.isNaN(time)) return null;
      query.set(key, value);
      if (key === "from") from = time;
      else to = time;
    }
  }
  if (from !== null && to !== null && from > to) return null;

  return query;
}

export const AUDIT_ACTION_LABELS: Record<AuditAction, string> = {
  STAFF_ACCOUNT_CREATED: "Staff account created",
  STAFF_ACCOUNT_ACTIVATED: "Staff account activated (code)",
  STAFF_ACTIVATION_CODE_REISSUED: "Activation code reissued",
  ACCOUNT_ACTIVATED: "Account activated",
  ACCOUNT_DEACTIVATED: "Account deactivated",
  STAFF_PASSWORD_RESET: "Staff password reset",
  FIRST_LOGIN_PASSWORD_CHANGED: "First-login password changed",
};

export function auditActionLabel(action: string): string {
  return (AUDIT_ACTION_LABELS as Record<string, string>)[action] ?? action;
}

/** One event as returned by the backend: operational metadata only. */
export type AdminAuditEvent = {
  id: string;
  occurredAt: string;
  actorId: string | null;
  action: string;
  targetType: string | null;
  targetId: string | null;
};

export type AdminAuditEventPage = {
  items: AdminAuditEvent[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type AdminSystemOverview = {
  since: string;
  auditEvents: number;
  accountsCreated: number;
  accountsDeactivated: number;
  passwordResets: number;
};
