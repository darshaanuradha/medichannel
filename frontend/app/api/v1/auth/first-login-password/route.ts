import { NextRequest } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  noStoreEmpty,
  noStoreJson,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

/*
 * AD-03 (proposed — pending TL-01/TL-04 review): replace an ADMIN-issued temporary password.
 *
 *   POST /api/v1/auth/first-login-password  { email, temporaryPassword, newPassword }
 *
 * No session is created here; after a 204 the user signs in with the new password.
 * Error messages are generic and never echo submitted values.
 */

const MAX_EMAIL_LENGTH = 254;
const MAX_PASSWORD_LENGTH = 128;

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const input: unknown = await request.json().catch(() => null);
  if (!isChangeRequest(input)) {
    return noStoreJson({ error: "Invalid password change request" }, 400);
  }

  try {
    const backendResponse = await requestBackend("auth/first-login-password", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        email: input.email,
        temporaryPassword: input.temporaryPassword,
        newPassword: input.newPassword,
      }),
    });

    if (backendResponse.status === 204) {
      return noStoreEmpty(204);
    }
    if (backendResponse.status === 401) {
      return noStoreJson({ error: "Invalid email or temporary password" }, 401);
    }
    if (backendResponse.status === 400) {
      return noStoreJson(
        {
          error: "New password must have at least 8 characters with a letter, a digit and a symbol, "
            + "and must differ from the temporary password",
        },
        400,
      );
    }
    return noStoreJson({ error: "Password service is unavailable" }, 502);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson({ error: "Server-side backend forwarding is not configured" }, 503);
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson({ error: "Password service is unavailable" }, 503);
    }
    throw error;
  }
}

function isChangeRequest(
  value: unknown,
): value is { email: string; temporaryPassword: string; newPassword: string } {
  if (!value || typeof value !== "object") {
    return false;
  }
  const body = value as Record<string, unknown>;
  return typeof body.email === "string"
    && body.email.trim().length > 0
    && body.email.length <= MAX_EMAIL_LENGTH
    && typeof body.temporaryPassword === "string"
    && body.temporaryPassword.length > 0
    && body.temporaryPassword.length <= MAX_PASSWORD_LENGTH
    && typeof body.newPassword === "string"
    && body.newPassword.length > 0
    && body.newPassword.length <= MAX_PASSWORD_LENGTH;
}
