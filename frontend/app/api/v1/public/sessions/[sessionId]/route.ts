import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
} from "@/lib/server-bff";

type RouteContext = {
  params: Promise<{ sessionId: string }>;
};

export async function GET(_request: NextRequest, context: RouteContext) {
  const { sessionId } = await context.params;
  if (!/^[1-9]\d{0,18}$/.test(sessionId)) {
    return noStoreJson({ error: "Invalid session identifier" }, 400);
  }

  try {
    const backendResponse = await requestBackend(`public/sessions/${sessionId}`, {
      method: "GET",
    });
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!body || typeof body !== "object" || typeof (body as { id?: unknown }).id !== "number") {
        return noStoreJson({ error: "Discovery service returned an invalid response" }, 502);
      }
      return noStoreJson(body, 200);
    }
    if (backendResponse.status === 404) {
      return noStoreJson({ error: "Session was not found" }, 404);
    }
    if (backendResponse.status === 400) {
      return noStoreJson({ error: "Invalid session identifier" }, 400);
    }
    return noStoreJson({ error: "Discovery service is unavailable" }, 502);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson({ error: "Server-side backend forwarding is not configured" }, 503);
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson({ error: "Discovery service is unavailable" }, 503);
    }
    throw error;
  }
}

function noStoreJson(body: unknown, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}
