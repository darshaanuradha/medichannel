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
  "ACCOUNT_UNLOCKED",
  "STAFF_PASSWORD_RESET",
  "FIRST_LOGIN_PASSWORD_CHANGED",
  "LOGIN_SUCCEEDED",
  "LOGIN_FAILED",
  "CONSULTATION_OPENED",
  "SESSION_CREATED",
  "SESSION_UPDATED",
  "SESSION_DELAYED",
  "SESSION_CANCELLED",
  "APPOINTMENT_ARRIVED",
  "PAYMENT_RECORDED",
  "WALK_IN_APPOINTMENT_CREATED",
  "NOTICE_CREATED",
  "NOTICE_UPDATED",
  "NOTICE_PUBLISHED",
  "NOTICE_UNPUBLISHED",
  "NOTICE_DELETED",
  "FEEDBACK_APPROVED",
  "FEEDBACK_HIDDEN",
  "FEEDBACK_DELETED",
] as const;

export type AuditAction = (typeof AUDIT_ACTIONS)[number];

export const AUDIT_TARGET_TYPES = [
  "USER",
  "SESSION",
  "APPOINTMENT",
  "CONSULTATION",
  "PAYMENT",
  "NOTICE",
  "FEEDBACK",
] as const;

const ACTIONS = new Set<string>(AUDIT_ACTIONS);
const ALLOWED_TARGET_TYPES = new Set<string>(AUDIT_TARGET_TYPES);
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
    if (!ALLOWED_TARGET_TYPES.has(targetType)) return null;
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
  ACCOUNT_UNLOCKED: "Account unlocked",
  STAFF_PASSWORD_RESET: "Staff password reset",
  FIRST_LOGIN_PASSWORD_CHANGED: "First-login password changed",
  LOGIN_SUCCEEDED: "User login succeeded",
  LOGIN_FAILED: "User login failed",
  CONSULTATION_OPENED: "Consultation record opened",
  SESSION_CREATED: "Session created",
  SESSION_UPDATED: "Session updated",
  SESSION_DELAYED: "Session delayed",
  SESSION_CANCELLED: "Session cancelled",
  APPOINTMENT_ARRIVED: "Appointment marked arrived",
  PAYMENT_RECORDED: "Payment recorded",
  WALK_IN_APPOINTMENT_CREATED: "Walk-in appointment created",
  NOTICE_CREATED: "Notice created",
  NOTICE_UPDATED: "Notice updated",
  NOTICE_PUBLISHED: "Notice published",
  NOTICE_UNPUBLISHED: "Notice unpublished",
  NOTICE_DELETED: "Notice deleted",
  FEEDBACK_APPROVED: "Feedback approved",
  FEEDBACK_HIDDEN: "Feedback hidden",
  FEEDBACK_DELETED: "Feedback deleted",
};

export function auditActionLabel(action: string): string {
  return (AUDIT_ACTION_LABELS as Record<string, string>)[action] ?? action;
}

/** One event as returned by the backend: operational metadata + client IP only. */
export type AdminAuditEvent = {
  id: string;
  occurredAt: string;
  actorId: string | null;
  action: string;
  targetType: string | null;
  targetId: string | null;
  ipAddress?: string | null;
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
