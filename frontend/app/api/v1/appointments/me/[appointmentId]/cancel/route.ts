import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

type RouteContext = {
  params: Promise<{ appointmentId: string }>;
};

export async function POST(request: NextRequest, context: RouteContext) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const { appointmentId } = await context.params;
  if (!/^[1-9]\d{0,18}$/.test(appointmentId)) {
    return noStoreJson({ error: "Invalid appointment identifier" }, 400);
  }

  try {
    const backendResponse = await requestBackend(
      `appointments/me/${appointmentId}/cancel`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
        },
      },
    );

    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (
        !body
        || typeof body !== "object"
        || typeof (body as { appointmentId?: unknown }).appointmentId !== "number"
        || typeof (body as { status?: unknown }).status !== "string"
      ) {
        return noStoreJson({ error: "Cancellation service returned an invalid response" }, 502);
      }
      return noStoreJson(body, 200);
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
    if (backendResponse.status === 409) {
      const message = await extractSafeError(
        backendResponse,
        "This appointment cannot be cancelled",
      );
      return noStoreJson({ error: message }, 409);
    }
    return noStoreJson({ error: "Cancellation service is unavailable" }, 502);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      );
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson({ error: "Cancellation service is unavailable" }, 503);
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
