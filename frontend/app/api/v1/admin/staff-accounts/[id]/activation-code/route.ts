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

type RouteContext = {
  params: Promise<{ id: string }>;
};

export async function POST(request: NextRequest, context: RouteContext) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }
  if (request.nextUrl.search) {
    return noStoreJson({ error: "Activation code reissue request is invalid" }, 400);
  }

  const readResult = await readBoundedRequestBytes(request, 16_384);
  if ("error" in readResult) {
    return readResult.error;
  }
  if (readResult.bytes.byteLength > 0) {
    return noStoreJson({ error: "Unexpected request body" }, 400);
  }

  const { id } = await context.params;
  if (!/^[1-9]\d{0,18}$/.test(id)) {
    return noStoreJson({ error: "Invalid staff account ID" }, 400);
  }

  const admin = await requireAdminSession(request);
  if (admin.response) {
    return admin.response;
  }

  try {
    const backendResponse = await requestBackend(
      `admin/staff-accounts/${id}/activation-code`,
      {
        method: "POST",
        headers: { Authorization: `Bearer ${admin.token}` },
      },
    );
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
    if (!backendResponse.headers.get("content-type")?.toLowerCase().includes("application/json")) {
      return noStoreJson(
        { error: "Backend returned an invalid response" },
        502,
      );
    }
    const body = await backendResponse.text();
    const response = new NextResponse(body, {
      status: backendResponse.status,
      headers: { "Content-Type": backendResponse.headers.get("content-type") ?? "application/json" },
    });
    response.headers.set("Cache-Control", "no-store");
    return response;
  } catch (error) {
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
