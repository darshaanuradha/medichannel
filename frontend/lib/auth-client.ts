"use client";

import { isCurrentUser } from "@/lib/auth-contract";
import type { CurrentUser } from "@/lib/auth-contract";

export async function submitAuthRequest(
  action: "login" | "register" | "logout",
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
    throw new Error(error);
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

function isErrorResponse(value: unknown): value is { error: string } {
  return !!value
    && typeof value === "object"
    && "error" in value
    && typeof value.error === "string";
}
