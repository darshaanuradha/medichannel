import { NextRequest, NextResponse } from "next/server";
import { sanitizeAppointmentHistoryQuery } from "@/lib/customer-appointments";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const sanitized = sanitizeAppointmentHistoryQuery(request.nextUrl.searchParams);
  if ("error" in sanitized) {
    return noStoreJson({ error: sanitized.error }, 400);
  }

  try {
    const backendResponse = await requestBackend(
      "appointments/me",
      {
        method: "GET",
        headers: {
          Authorization: `Bearer ${token}`,
        },
      },
      sanitized.params,
    );

    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!body || typeof body !== "object" || !Array.isArray((body as { items?: unknown }).items)) {
        return noStoreJson({ error: "Appointments service returned an invalid response" }, 502);
      }
      return noStoreJson(body, 200);
    }

    if (backendResponse.status === 400) {
      return noStoreJson({ error: "Invalid appointment query parameter" }, 400);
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
      return noStoreJson({ error: "Appointment was not found" }, 404);
    }
    return noStoreJson({ error: "Appointments service is unavailable" }, 502);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson({ error: "Server-side backend forwarding is not configured" }, 503);
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson({ error: "Appointments service is unavailable" }, 503);
    }
    throw error;
  }
}

function noStoreJson(body: unknown, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}
