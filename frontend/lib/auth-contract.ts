export const canonicalRoles = ["ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"] as const;

export type CanonicalRole = (typeof canonicalRoles)[number];
export type FrontendRole = "patient" | "doctor" | "staff" | "admin";

export interface CurrentUser {
  userId: string;
  role: CanonicalRole;
  displayName?: string | null;
}

export const roleHome: Record<CanonicalRole, string> = {
  CUSTOMER: "/patient/dashboard",
  DOCTOR: "/doctor/dashboard",
  MANAGER: "/staff/dashboard",
  ADMIN: "/admin/dashboard",
};

export const roleProfile: Record<CanonicalRole, string> = {
  CUSTOMER: "/patient/profile",
  DOCTOR: "/doctor/profile",
  MANAGER: "/staff/profile",
  ADMIN: "/admin/profile",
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
  const validDisplayName = user.displayName === undefined
    || user.displayName === null
    || typeof user.displayName === "string";

  return typeof user.userId === "string"
    && /^[1-9]\d*$/.test(user.userId)
    && isCanonicalRole(user.role)
    && validDisplayName;
}

export function getUserDisplayName(user: CurrentUser): string | null {
  if (typeof user.displayName !== "string") {
    return null;
  }
  const trimmed = user.displayName.trim();
  return trimmed.length > 0 ? trimmed : null;
}

export function getUserInitials(displayName: string): string {
  const parts = displayName
    .trim()
    .replace(/^dr\.?\s+/i, "")
    .split(/\s+/)
    .filter(Boolean);
  if (parts.length === 0) {
    return "";
  }
  if (parts.length === 1) {
    return parts[0].slice(0, 2).toUpperCase();
  }
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}
