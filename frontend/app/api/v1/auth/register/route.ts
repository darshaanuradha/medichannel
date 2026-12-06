import { NextRequest, NextResponse } from "next/server";
import {
  extractRegistrationPayload,
  sanitizeFieldErrors,
  validateRegistrationFields,
} from "@/lib/registration-validation";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const input: unknown = await request.json().catch(() => null);
  const payload = extractRegistrationPayload(input);
  if (!payload) {
    return noStoreJson(
      { error: "Invalid registration request" },
      400,
    );
  }

  const validationErrors = validateRegistrationFields(payload);
  if (Object.keys(validationErrors).length > 0) {
    return noStoreJson(
      {
        error: "Invalid registration request",
        fieldErrors: validationErrors,
      },
      400,
    );
  }

  try {
    const backendResponse = await requestBackend("auth/register", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    if (backendResponse.status === 201) {
      return noStoreJson(
        { message: "Account created. Sign in to continue." },
        201,
      );
    }
    if (backendResponse.status === 409) {
      return noStoreJson(
        { error: "Registration could not be completed" },
        409,
      );
    }
    if (backendResponse.status === 400) {
      const backendBody: unknown = await backendResponse.json().catch(() => null);
      const fieldErrors =
        backendBody && typeof backendBody === "object" && "fieldErrors" in backendBody
          ? sanitizeFieldErrors((backendBody as { fieldErrors: unknown }).fieldErrors)
          : undefined;
      return noStoreJson(
        fieldErrors
          ? { error: "Invalid registration request", fieldErrors }
          : { error: "Invalid registration request" },
        400,
      );
    }
    return noStoreJson(
      { error: "Registration service is unavailable" },
      502,
    );
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      );
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson(
        { error: "Registration service is unavailable" },
        503,
      );
    }
    throw error;
  }
}

function noStoreJson(body: Record<string, unknown>, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}
