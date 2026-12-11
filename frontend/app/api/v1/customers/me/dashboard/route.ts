import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json(
      { error: "Authentication required" },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
  }

  let upstream: Response;
  try {
    upstream = await requestBackend("customers/me/dashboard", {
      method: "GET",
      headers: {
        Accept: "application/json",
        Authorization: `Bearer ${token}`,
      },
    });
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    return NextResponse.json(
      { error: "Dashboard service is unavailable" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  if (upstream.status === 401) {
    const response = NextResponse.json(
      { error: "Authentication required" },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
    clearSessionCookie(response);
    return response;
  }

  if (!upstream.ok) {
    const failure = safeBackendFailure(upstream.status, null, "Dashboard service");
    failure.headers.set("Cache-Control", "no-store");
    return failure;
  }

  const payload = await upstream.json().catch(() => null);
  if (!payload || typeof payload !== "object") {
    return NextResponse.json(
      { error: "Unable to load customer dashboard" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(payload, {
    status: 200,
    headers: { "Cache-Control": "no-store" },
  });
}
