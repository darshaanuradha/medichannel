"use client";

import { isCurrentUser } from "@/lib/auth-contract";
import type { CurrentUser } from "@/lib/auth-contract";

export class AuthRequestError extends Error {
  readonly fieldErrors?: Record<string, string>;

  constructor(message: string, fieldErrors?: Record<string, string>) {
    super(message);
    this.name = "AuthRequestError";
    this.fieldErrors = fieldErrors;
  }
}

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
    throw new AuthRequestError("Unable to start a secure request. Please try again.");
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
    const fieldErrors = extractFieldErrors(responseBody);
    throw new AuthRequestError(error, fieldErrors);
  }

  if (action === "login") {
    if (!isCurrentUser(responseBody)) {
      throw new AuthRequestError("The authentication response is invalid");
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

function extractFieldErrors(value: unknown): Record<string, string> | undefined {
  if (!value || typeof value !== "object" || !("fieldErrors" in value)) {
    return undefined;
  }
  const raw = (value as { fieldErrors: unknown }).fieldErrors;
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
    return undefined;
  }

  const result: Record<string, string> = {};
  let hasEntries = false;
  for (const [key, entry] of Object.entries(raw as Record<string, unknown>)) {
    if (typeof entry === "string" && entry.trim().length > 0) {
      result[key] = entry.trim();
      hasEntries = true;
    }
  }
  return hasEntries ? result : undefined;
}
