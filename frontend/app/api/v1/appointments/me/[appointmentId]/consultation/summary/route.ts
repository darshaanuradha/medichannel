import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
} from "@/lib/server-bff";

interface RouteContext {
  params: Promise<{ appointmentId: string }>;
}

const NUMERIC_ID = /^[1-9]\d{0,18}$/;

export async function GET(request: NextRequest, context: RouteContext) {
  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json(
      { error: "Authentication required" },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
  }

  const { appointmentId } = await context.params;
  if (!NUMERIC_ID.test(appointmentId)) {
    return NextResponse.json(
      { error: "Invalid appointment ID" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  let upstream: Response;
  try {
    upstream = await requestBackend(
      `appointments/me/${appointmentId}/consultation/summary`,
      {
        method: "GET",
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
      { error: "Consultation summary service is unavailable" },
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

  if (upstream.status === 409 || upstream.status === 404) {
    const payload = await upstream.json().catch(() => null);
    const errorMessage =
      payload && typeof payload === "object" && typeof payload.error === "string"
        ? payload.error
        : upstream.status === 404
          ? "Consultation summary was not found"
          : "Consultation summary is available only after the appointment is completed";
    return NextResponse.json(
      { error: errorMessage },
      { status: upstream.status, headers: { "Cache-Control": "no-store" } },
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
      { error: "Unable to load consultation summary" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(payload, {
    status: 200,
    headers: { "Cache-Control": "no-store" },
  });
}
