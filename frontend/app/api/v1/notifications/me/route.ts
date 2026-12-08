import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
} from "@/lib/server-bff";

const NON_NEGATIVE_INT = /^\d{1,6}$/;
const POSITIVE_INT = /^[1-9]\d{0,2}$/;

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json(
      { error: "Authentication required" },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
  }

  const pageParam = request.nextUrl.searchParams.get("page") ?? "0";
  const sizeParam = request.nextUrl.searchParams.get("size") ?? "10";
  const unreadOnlyParam = request.nextUrl.searchParams.get("unreadOnly") ?? "false";

  if (!NON_NEGATIVE_INT.test(pageParam) || !POSITIVE_INT.test(sizeParam)) {
    return NextResponse.json(
      { error: "Invalid notification pagination parameter" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }
  if (unreadOnlyParam !== "true" && unreadOnlyParam !== "false") {
    return NextResponse.json(
      { error: "Invalid unreadOnly filter" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  const query = new URLSearchParams({
    page: pageParam,
    size: sizeParam,
    unreadOnly: unreadOnlyParam,
  });

  let upstream: Response;
  try {
    upstream = await requestBackend(
      "notifications/me",
      {
        method: "GET",
        headers: {
          Accept: "application/json",
          Authorization: `Bearer ${token}`,
        },
      },
      query,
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

  if (upstream.status === 400) {
    const errorPayload = await upstream.json().catch(() => null);
    const message =
      errorPayload && typeof errorPayload === "object" && typeof errorPayload.error === "string"
        ? errorPayload.error
        : "Invalid notification query parameter";
    return NextResponse.json(
      { error: message },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  if (!upstream.ok) {
    const failure = safeBackendFailure(upstream.status);
    failure.headers.set("Cache-Control", "no-store");
    return failure;
  }

  const payload = await upstream.json().catch(() => null);
  if (!payload || typeof payload !== "object") {
    return NextResponse.json(
      { error: "Unable to load notifications" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(payload, {
    status: 200,
    headers: { "Cache-Control": "no-store" },
  });
}
