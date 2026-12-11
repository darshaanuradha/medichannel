import { NextRequest, NextResponse } from "next/server";
import { sanitizeDoctorSearchQuery } from "@/lib/public-discovery";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const sanitized = sanitizeDoctorSearchQuery(request.nextUrl.searchParams);
  if ("error" in sanitized) {
    return noStoreJson({ error: sanitized.error }, 400);
  }

  try {
    const backendResponse = await requestBackend(
      "public/doctors",
      { method: "GET" },
      sanitized.params,
    );
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!body || typeof body !== "object" || !Array.isArray((body as { items?: unknown }).items)) {
        return noStoreJson({ error: "Discovery service returned an invalid response" }, 502);
      }
      const response = NextResponse.json(body, { status: 200 });
      response.headers.set("Cache-Control", "public, max-age=30");
      return response;
    }
    if (backendResponse.status === 400) {
      const backendError: unknown = await backendResponse.json().catch(() => null);
      const message =
        backendError && typeof backendError === "object" && "error" in backendError
          && typeof backendError.error === "string"
          ? backendError.error
          : "Invalid search filter";
      return noStoreJson({ error: message }, 400);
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
