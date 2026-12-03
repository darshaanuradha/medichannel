import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  noStoreJson,
  readBoundedRequestBytes,
  requireAdminSession,
  requestBackend,
  safeBackendFailure,
  stateChangingRequestError,
  unsupportedMethod,
  validRetryAfter,
} from "@/lib/server-bff";

const MAX_BODY_LENGTH = 16_384;
const ACCOUNT_STATUSES = new Set(["PENDING_ACTIVATION", "ACTIVE", "DEACTIVATED"]);

export async function GET(request: NextRequest) {
  const admin = await requireAdminSession(request);
  if (admin.response) {
    return admin.response;
  }

  const allowedKeys = new Set(["page", "size", "status"]);
  const entries = [...request.nextUrl.searchParams.entries()];
  if (entries.some(([key]) => !allowedKeys.has(key))) {
    return noStoreJson({ error: "Invalid pagination request" }, 400);
  }
  if (entries.some(([, value]) => value.trim() === "")) {
    return noStoreJson({ error: "Invalid pagination request" }, 400);
  }
  for (const key of allowedKeys) {
    const values = request.nextUrl.searchParams.getAll(key);
    if (values.length > 1) {
      return noStoreJson({ error: "Invalid pagination request" }, 400);
    }
  }

  const pageText = request.nextUrl.searchParams.get("page") ?? "0";
  const sizeText = request.nextUrl.searchParams.get("size") ?? "20";
  const status = request.nextUrl.searchParams.get("status");
  if (!/^(0|[1-9]\d*)$/.test(pageText) || !/^(?:[1-9]|[1-9]\d|100)$/.test(sizeText)) {
    return noStoreJson({ error: "Invalid pagination request" }, 400);
  }
  const page = Number(pageText);
  const size = Number(sizeText);
  if (!Number.isSafeInteger(page) || !Number.isSafeInteger(size) || size > 100) {
    return noStoreJson({ error: "Invalid pagination request" }, 400);
  }
  if (status !== null && !ACCOUNT_STATUSES.has(status)) {
    return noStoreJson({ error: "Invalid pagination request" }, 400);
  }

  const query = new URLSearchParams();
  query.set("page", String(page));
  query.set("size", String(size));
  if (status !== null) {
    query.set("status", status);
  }

  try {
    const backendResponse = await requestBackend(
      "admin/staff-accounts",
      { method: "GET", headers: { Authorization: `Bearer ${admin.token}` } },
      query,
    );
    return await forwardJsonResponse(backendResponse);
  } catch (error) {
    return networkError(error);
  }
}

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const admin = await requireAdminSession(request);
  if (admin.response) {
    return admin.response;
  }

  if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
    return noStoreJson({ error: "JSON request body required" }, 415);
  }
  const readResult = await readBoundedRequestBytes(request, MAX_BODY_LENGTH);
  if ("error" in readResult) {
    return readResult.error;
  }
  let input: unknown;
  try {
    const body = new TextDecoder("utf-8", { fatal: true }).decode(readResult.bytes);
    input = JSON.parse(body);
  } catch {
    return noStoreJson({ error: "Invalid staff account request" }, 400);
  }
  if (!isCreateStaffRequest(input)) {
    return noStoreJson({ error: "Invalid staff account request" }, 400);
  }

  try {
    const backendResponse = await requestBackend("admin/staff-accounts", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${admin.token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        displayName: input.displayName,
        email: input.email,
        role: input.role,
      }),
    });
    return await forwardJsonResponse(backendResponse);
  } catch (error) {
    return networkError(error);
  }
}

function isCreateStaffRequest(value: unknown): value is {
  displayName: string;
  email: string;
  role: "DOCTOR" | "MANAGER";
} {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  const keys = Object.keys(value).sort();
  if (keys.join(",") !== "displayName,email,role") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return typeof record.displayName === "string"
    && record.displayName.trim().length > 0
    && record.displayName.trim().length <= 200
    && typeof record.email === "string"
    && record.email.trim().length > 0
    && record.email.trim().length <= 254
    && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(record.email.trim())
    && (record.role === "DOCTOR" || record.role === "MANAGER");
}

async function forwardJsonResponse(backendResponse: Response): Promise<NextResponse> {
  if (!backendResponse.ok) {
    const response = safeBackendFailure(
      backendResponse.status,
      backendResponse.status === 429 ? validRetryAfter(backendResponse) : null,
    );
    if (backendResponse.status === 401) {
      clearSessionCookie(response);
    }
    return response;
  }

  if (backendResponse.status === 204) {
    return noStoreJson(null, 204);
  }
  const contentType = backendResponse.headers.get("content-type");
  if (!contentType?.toLowerCase().includes("application/json")) {
    return noStoreJson(
      { error: "Backend returned an invalid response" },
      502,
    );
  }
  const body = await backendResponse.text();
  const response = new NextResponse(body, {
    status: backendResponse.status,
    headers: { "Content-Type": contentType },
  });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

function networkError(error: unknown): NextResponse {
  if (error instanceof BackendConfigurationError) {
    return noStoreJson(
      { error: "Server-side backend forwarding is not configured" },
      503,
    );
  }
  if (error instanceof BackendUnavailableError) {
    return noStoreJson(
      { error: "Staff account operation is temporarily unavailable" },
      503,
    );
  }
  throw error;
}

export function PUT() {
  return unsupportedMethod();
}

export function HEAD() {
  return unsupportedMethod();
}

export function PATCH() {
  return unsupportedMethod();
}

export function DELETE() {
  return unsupportedMethod();
}

export function OPTIONS() {
  return unsupportedMethod();
}
