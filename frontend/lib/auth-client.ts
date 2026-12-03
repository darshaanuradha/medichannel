"use client";

import { isCurrentUser } from "@/lib/auth-contract";
import type { CurrentUser } from "@/lib/auth-contract";

/** Carries the optional machine-readable `code` from a BFF error body (AD-03). */
export class AuthRequestError extends Error {
  constructor(message: string, readonly code?: string) {
    super(message);
    this.name = "AuthRequestError";
  }
}

export async function submitAuthRequest(
  action: "login" | "register" | "logout" | "first-login-password",
  body?: Record<string, string>,
): Promise<CurrentUser | void> {
  const csrfResponse = await fetch("/api/v1/auth/csrf", {
    cache: "no-store",
    credentials: "same-origin",
  });
  const csrfBody: unknown = await csrfResponse.json().catch(() => null);
  if (!csrfResponse.ok || !isCsrfResponse(csrfBody)) {
    throw new Error("Unable to start a secure request. Please try again.");
  }

  const response = await fetch(`/api/v1/auth/${action}`, {
    method: "POST",
    cache: "no-store",
    credentials: "same-origin",
    headers: {
      "Content-Type": "application/json",
      "X-CSRF-Token": csrfBody.csrfToken,
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const responseBody: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    const error = isErrorResponse(responseBody)
      ? responseBody.error
      : "The request could not be completed";
    const code = isErrorResponse(responseBody) && typeof responseBody.code === "string"
      ? responseBody.code
      : undefined;
    throw new AuthRequestError(error, code);
  }

  if (action === "login") {
    if (!isCurrentUser(responseBody)) {
      throw new Error("The authentication response is invalid");
    }
    return responseBody;
  }
}

function isCsrfResponse(value: unknown): value is { csrfToken: string } {
  return !!value
    && typeof value === "object"
    && "csrfToken" in value
    && typeof value.csrfToken === "string"
    && value.csrfToken.length > 0;
}

function isErrorResponse(value: unknown): value is { error: string; code?: unknown } {
  return !!value
    && typeof value === "object"
    && "error" in value
    && typeof value.error === "string";
}
