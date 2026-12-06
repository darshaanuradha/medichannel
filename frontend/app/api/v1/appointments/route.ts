import { NextRequest, NextResponse } from "next/server";
import {
  extractBookingPayload,
  isBookingResponse,
  sanitizeBookingFieldErrors,
  validateBookingFields,
} from "@/lib/appointment-booking";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const input: unknown = await request.json().catch(() => null);
  const payload = extractBookingPayload(input);
  if (!payload) {
    return noStoreJson(
      {
        error: "Invalid booking request",
        fieldErrors: {
          sessionId: "Please select an available session",
          reason: "Reason for visit is required",
        },
      },
      400,
    );
  }

  const validationErrors = validateBookingFields(payload.sessionId, payload.reason);
  if (Object.keys(validationErrors).length > 0) {
    return noStoreJson(
      {
        error: "Invalid booking request",
        fieldErrors: validationErrors,
      },
      400,
    );
  }

  try {
    const backendResponse = await requestBackend("appointments", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(payload),
    });

    if (backendResponse.status === 201) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!isBookingResponse(body)) {
        return noStoreJson({ error: "Booking service returned an invalid response" }, 502);
      }
      return noStoreJson(body, 201);
    }

    if (backendResponse.status === 400) {
      const backendBody: unknown = await backendResponse.json().catch(() => null);
      const fieldErrors =
        backendBody && typeof backendBody === "object" && "fieldErrors" in backendBody
          ? sanitizeBookingFieldErrors((backendBody as { fieldErrors: unknown }).fieldErrors)
          : undefined;
      return noStoreJson(
        fieldErrors
          ? { error: "Invalid booking request", fieldErrors }
          : { error: "Invalid booking request" },
        400,
      );
    }

    if (backendResponse.status === 401) {
      const response = noStoreJson({ error: "Authentication required" }, 401);
      clearSessionCookie(response);
      return response;
    }

    if (backendResponse.status === 403) {
      return noStoreJson({ error: "Access denied" }, 403);
    }

    if (backendResponse.status === 404) {
      const message = await extractSafeError(backendResponse, "Requested session or profile was not found");
      return noStoreJson({ error: message }, 404);
    }

    if (backendResponse.status === 409) {
      const message = await extractSafeError(backendResponse, "Appointment could not be booked");
      return noStoreJson({ error: message }, 409);
    }

    return noStoreJson({ error: "Booking service is unavailable" }, 502);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      );
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson(
        { error: "Booking service is unavailable" },
        503,
      );
    }
    throw error;
  }
}

async function extractSafeError(response: Response, fallback: string): Promise<string> {
  const body: unknown = await response.json().catch(() => null);
  if (body && typeof body === "object" && "error" in body && typeof body.error === "string") {
    const trimmed = body.error.trim();
    if (trimmed.length > 0 && trimmed.length <= 200) {
      return trimmed;
    }
  }
  return fallback;
}

function noStoreJson(body: unknown, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}
