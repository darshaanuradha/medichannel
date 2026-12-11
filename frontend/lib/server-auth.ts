import { connection } from "next/server";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { isCurrentUser, roleHome } from "@/lib/auth-contract";
import type { CanonicalRole, CurrentUser } from "@/lib/auth-contract";
import { requestBackend, SESSION_COOKIE } from "@/lib/server-bff";

export async function getCurrentUser(): Promise<CurrentUser | null> {
  await connection();
  const cookieStore = await cookies();
  const token = cookieStore.get(SESSION_COOKIE)?.value;
  if (!token) {
    return null;
  }

  const response = await requestBackend("auth/me", {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (response.status === 401) {
    return null;
  }
  if (!response.ok) {
    throw new Error("Unable to verify the current MediChannel session");
  }

  const body: unknown = await response.json();
  if (!isCurrentUser(body)) {
    throw new Error("The current-user response is invalid");
  }

  if (!body.displayName && body.role === "CUSTOMER") {
    try {
      const profileResponse = await requestBackend("customers/me/profile", {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (profileResponse.ok) {
        const profile: unknown = await profileResponse.json().catch(() => null);
        if (
          profile
          && typeof profile === "object"
          && typeof (profile as { fullName?: unknown }).fullName === "string"
        ) {
          const fullName = (profile as { fullName: string }).fullName.trim();
          if (fullName.length > 0) {
            return { ...body, displayName: fullName };
          }
        }
      }
    } catch {
      // Keep the authenticated user object if profile lookup is unavailable.
    }
  }

  return body;
}

export async function requireRole(role: CanonicalRole): Promise<CurrentUser> {
  const user = await getCurrentUser();
  if (!user) {
    redirect("/login");
  }
  if (user.role !== role) {
    redirect(roleHome[user.role]);
  }
  return user;
}
