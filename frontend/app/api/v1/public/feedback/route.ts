import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  isAllowedBackendQuery,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const query = request.nextUrl.searchParams;
  if (!isAllowedBackendQuery("public/feedback", query)) {
    return NextResponse.json(
      { error: "Invalid feedback query parameters" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  try {
    const backendResponse = await requestBackend(
      "public/feedback",
      { method: "GET" },
      query,
    );
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!body || typeof body !== "object") {
        return NextResponse.json(
          { error: "Feedback service returned an invalid response" },
          { status: 502, headers: { "Cache-Control": "no-store" } },
        );
      }
      return NextResponse.json(body, {
        status: 200,
        headers: { "Cache-Control": "public, max-age=60" },
      });
    }
    return NextResponse.json(
      { error: "Unable to load doctor feedback" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    if (error instanceof BackendUnavailableError) {
      return NextResponse.json(
        { error: "Feedback service is unavailable" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    throw error;
  }
}
