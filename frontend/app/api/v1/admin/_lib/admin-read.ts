import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
} from "@/lib/server-bff";

/*
 * AD-04 (proposed — pending TL-04 review): shared forwarding for read-only ADMIN BFF routes.
 * Backend error bodies are replaced with fixed messages and responses are never cached.
 */
export async function forwardAdminRead(
  request: NextRequest,
  backendPath: string,
  query?: URLSearchParams,
): Promise<NextResponse> {
  const token = readSessionToken(request);
  if (!token) {
    return noStore({ error: "Authentication required" }, 401);
  }

  try {
    const backendResponse = await requestBackend(
      backendPath,
      { method: "GET", headers: { Authorization: `Bearer ${token}` } },
      query,
    );
    if (!backendResponse.ok) {
      const response = safeFailure(backendResponse.status);
      if (backendResponse.status === 401) {
        clearSessionCookie(response);
      }
      return response;
    }

    const contentType = backendResponse.headers.get("content-type");
    if (!contentType?.toLowerCase().includes("application/json")) {
      return noStore({ error: "Backend returned an invalid response" }, 502);
    }
    return new NextResponse(await backendResponse.text(), {
      status: 200,
      headers: { "Content-Type": contentType, "Cache-Control": "no-store" },
    });
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStore({ error: "Server-side backend forwarding is not configured" }, 503);
    }
    if (error instanceof BackendUnavailableError) {
      return noStore({ error: "Backend service is unavailable" }, 503);
    }
    throw error;
  }
}

export function noStore(body: Record<string, string>, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

function safeFailure(status: number): NextResponse {
  const messages: Record<number, string> = {
    400: "Invalid audit request",
    401: "Authentication required",
    403: "Access denied",
  };
  const message = messages[status];
  return message ? noStore({ error: message }, status) : noStore({ error: "Audit service is unavailable" }, 502);
}
