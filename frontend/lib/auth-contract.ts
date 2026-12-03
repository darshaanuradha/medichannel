export const canonicalRoles = ["ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"] as const;

export type CanonicalRole = (typeof canonicalRoles)[number];
export type FrontendRole = "patient" | "doctor" | "staff" | "admin";

export interface CurrentUser {
  userId: string;
  role: CanonicalRole;
}

export const roleHome: Record<CanonicalRole, string> = {
  CUSTOMER: "/patient/dashboard",
  DOCTOR: "/doctor/dashboard",
  MANAGER: "/staff/dashboard",
  ADMIN: "/admin/dashboard",
};

export const rolePage: Record<CanonicalRole, FrontendRole> = {
  CUSTOMER: "patient",
  DOCTOR: "doctor",
  MANAGER: "staff",
  ADMIN: "admin",
};

// AD-03 (proposed — pending TL-01 review): login refused until a temporary password is replaced.
export const PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

export function isCanonicalRole(value: unknown): value is CanonicalRole {
  return typeof value === "string"
    && (canonicalRoles as readonly string[]).includes(value);
}

export function isCurrentUser(value: unknown): value is CurrentUser {
  if (!value || typeof value !== "object") {
    return false;
  }

  const user = value as Record<string, unknown>;
  return typeof user.userId === "string"
    && /^[1-9]\d*$/.test(user.userId)
    && isCanonicalRole(user.role);
}
