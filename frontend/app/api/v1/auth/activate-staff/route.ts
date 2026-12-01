import { NextRequest } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  noStoreJson,
  noStoreEmpty,
  readBoundedRequestBytes,
  requestBackend,
  safeBackendFailure,
  stateChangingRequestError,
  unsupportedMethod,
  validRetryAfter,
} from "@/lib/server-bff";

const MAX_BODY_LENGTH = 16_384;

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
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
    return noStoreJson({ error: "Invalid staff activation request" }, 400);
  }
  if (!isActivateStaffRequest(input)) {
    return noStoreJson({ error: "Invalid staff activation request" }, 400);
  }

  try {
    const backendResponse = await requestBackend("auth/activate-staff", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        email: input.email,
        activationCode: input.activationCode,
        password: input.password,
      }),
    });
    if (!backendResponse.ok) {
      return safeBackendFailure(
        backendResponse.status,
        backendResponse.status === 429 ? validRetryAfter(backendResponse) : null,
      );
    }
    if (backendResponse.status !== 204) {
      return noStoreJson(
        { error: "Backend returned an invalid response" },
        502,
      );
    }
    return noStoreEmpty(204);
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      );
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson(
        { error: "Staff activation service is temporarily unavailable" },
        503,
      );
    }
    throw error;
  }
}

function isActivateStaffRequest(value: unknown): value is {
  email: string;
  activationCode: string;
  password: string;
} {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  const keys = Object.keys(value).sort();
  if (keys.join(",") !== "activationCode,email,password") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return typeof record.email === "string"
    && record.email.trim().length > 0
    && record.email.trim().length <= 254
    && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(record.email.trim())
    && typeof record.activationCode === "string"
    && record.activationCode.trim().length > 0
    && record.activationCode.length <= 43
    && typeof record.password === "string"
    && record.password.length > 0
    && record.password.length <= 1024;
}

export function GET() {
  return unsupportedMethod();
}

export function HEAD() {
  return unsupportedMethod();
}

export function PUT() {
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
