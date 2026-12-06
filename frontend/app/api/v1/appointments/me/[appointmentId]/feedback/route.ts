import { NextRequest, NextResponse } from "next/server";
import { extractFeedbackPayload } from "@/lib/consultation-summary";
import {
  BackendConfigurationError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
  stateChangingRequestError,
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
      `appointments/me/${appointmentId}/feedback`,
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
      { error: "Feedback service is unavailable" },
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
      { error: "Unable to load feedback" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(payload, {
    status: 200,
    headers: { "Cache-Control": "no-store" },
  });
}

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

  const { appointmentId } = await context.params;
  if (!NUMERIC_ID.test(appointmentId)) {
    return NextResponse.json(
      { error: "Invalid appointment ID" },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  const rawBody = await request.json().catch(() => null);
  const { payload, fieldErrors } = extractFeedbackPayload(rawBody);
  if (!payload) {
    const firstError =
      fieldErrors.rating ?? fieldErrors.comment ?? "Invalid feedback request";
    return NextResponse.json(
      { error: firstError, fieldErrors },
      { status: 400, headers: { "Cache-Control": "no-store" } },
    );
  }

  let upstream: Response;
  try {
    upstream = await requestBackend(
      `appointments/me/${appointmentId}/feedback`,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify(payload),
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
      { error: "Feedback service is unavailable" },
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

  if (upstream.status === 400 || upstream.status === 409) {
    const errorPayload = await upstream.json().catch(() => null);
    const errorMessage =
      errorPayload && typeof errorPayload === "object" && typeof errorPayload.error === "string"
        ? errorPayload.error
        : upstream.status === 400
          ? "Invalid feedback request"
          : "Feedback could not be submitted for this appointment";
    const upstreamFieldErrors =
      errorPayload && typeof errorPayload === "object" && errorPayload.fieldErrors
        ? { fieldErrors: errorPayload.fieldErrors }
        : {};
    return NextResponse.json(
      { error: errorMessage, ...upstreamFieldErrors },
      { status: upstream.status, headers: { "Cache-Control": "no-store" } },
    );
  }

  if (!upstream.ok) {
    const failure = safeBackendFailure(upstream.status);
    failure.headers.set("Cache-Control", "no-store");
    return failure;
  }

  const created = await upstream.json().catch(() => null);
  if (!created || typeof created !== "object") {
    return NextResponse.json(
      { error: "Unable to submit feedback" },
      { status: 502, headers: { "Cache-Control": "no-store" } },
    );
  }

  return NextResponse.json(created, {
    status: 201,
    headers: { "Cache-Control": "no-store" },
  });
}
