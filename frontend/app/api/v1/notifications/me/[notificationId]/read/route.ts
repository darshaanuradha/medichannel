import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
  stateChangingRequestError,
} from "@/lib/server-bff";

interface RouteContext {
  params: Promise<{ notificationId: string }>;
}

const NUMERIC_ID = /^[1-9]\d{0,18}$/;

export async function POST(request: NextRequest, context: RouteContext) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    csrfError.headers.set("Cache-Control", "no-store");
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json(
      { error: "Authentication required" },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
  }

  const { notificationId } = await context.params;
  if (!NUMERIC_ID.test(notificationId)) {
    return NextResponse.json(
      { error: "Invalid notification ID" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  let upstream: Response;
  try {
    upstream = await requestBackend(
      `notifications/me/${notificationId}/read`,
      {
        method: "POST",
        headers: {
          Accept: "application/json",
          Authorization: `Bearer ${token}`,
        },
      },
    );
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    return NextResponse.json(
      { error: "Notification service is unavailable" },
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
    const failure = safeBackendFailure(upstream.status);
    failure.headers.set("Cache-Control", "no-store");
    return failure;
  }

  const payload = await upstream.json().catch(() => null);
  if (!payload || typeof payload !== "object") {
    return NextResponse.json(
      { error: "Unable to update notification" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(payload, {
    status: 200,
    headers: { "Cache-Control": "no-store" },
  });
}
