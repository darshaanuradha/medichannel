import { NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
} from "@/lib/server-bff";

export async function GET() {
  try {
    const backendResponse = await requestBackend("public/specialisations", {
      method: "GET",
    });
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!Array.isArray(body)) {
        return noStoreJson({ error: "Discovery service returned an invalid response" }, 502);
      }
      const response = NextResponse.json(body, { status: 200 });
      response.headers.set("Cache-Control", "public, max-age=60");
      return response;
    }
    return noStoreJson({ error: "Unable to load specialisations" }, 502);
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
