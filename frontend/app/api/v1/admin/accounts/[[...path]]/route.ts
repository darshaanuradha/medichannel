import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

/*
 * AD-05 (proposed — pending TL-01/TL-04 review): BFF route for ADMIN account administration.
 *
 *   GET  /api/v1/admin/accounts?page=&size=&role=&active=   list accounts
 *   POST /api/v1/admin/accounts                              create DOCTOR/MANAGER account
 *   POST /api/v1/admin/accounts/{id}/activate                activate account
 *   POST /api/v1/admin/accounts/{id}/deactivate              deactivate account
 *   POST /api/v1/admin/accounts/{id}/reset-password          AD-03: one-time temporary password
 *
 * ADMIN authorization is enforced by the backend; this route only forwards strictly
 * validated requests with the session token and never echoes submitted values.
 */

type RouteContext = {
  params: Promise<{ path?: string[] }>;
};

const ACCOUNT_ID = /^[1-9]\d{0,18}$/;
const ROLES = new Set(["ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"]);
const MAX_BODY_LENGTH = 4_096;

export async function GET(request: NextRequest, context: RouteContext) {
  const { path = [] } = await context.params;
  if (path.length !== 0) {
    return notAvailable();
  }

  const query = listQuery(request.nextUrl.searchParams);
  if (!query) {
    return NextResponse.json({ error: "Invalid account query" }, { status: 400 });
  }

  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json({ error: "Authentication required" }, { status: 401 });
  }

  return forward("admin/accounts", { method: "GET", headers: bearer(token) }, query);
}

export async function POST(request: NextRequest, context: RouteContext) {
  const { path = [] } = await context.params;
  const isCreate = path.length === 0;
  const isStatusChange = path.length === 2
    && ACCOUNT_ID.test(path[0])
    && (path[1] === "activate"
      || path[1] === "deactivate"
      || path[1] === "unlock"
      || path[1] === "reset-password");
  if ((!isCreate && !isStatusChange) || request.nextUrl.search) {
    return notAvailable();
  }

  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json({ error: "Authentication required" }, { status: 401 });
  }

  if (isStatusChange) {
    return forward(`admin/accounts/${path[0]}/${path[1]}`, {
      method: "POST",
      headers: bearer(token),
    });
  }

  if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
    return NextResponse.json({ error: "JSON request body required" }, { status: 415 });
  }
  const body = await request.text();
  if (body.length > MAX_BODY_LENGTH) {
    return NextResponse.json({ error: "Request body is too large" }, { status: 413 });
  }

  return forward("admin/accounts", {
    method: "POST",
    headers: { ...bearer(token), "Content-Type": "application/json" },
    body,
  });
}

function listQuery(params: URLSearchParams): URLSearchParams | null {
  const allowed = new Set(["page", "size", "role", "active", "search"]);
  for (const key of params.keys()) {
    if (!allowed.has(key) || params.getAll(key).length > 1) {
      return null;
    }
  }

  const query = new URLSearchParams();
  const page = params.get("page");
  const size = params.get("size");
  const role = params.get("role");
  const active = params.get("active");
  const search = params.get("search");

  if (page !== null) {
    if (!/^\d{1,6}$/.test(page)) return null;
    query.set("page", String(Number(page)));
  }
  if (size !== null) {
    if (!/^\d{1,3}$/.test(size) || Number(size) < 1 || Number(size) > 100) return null;
    query.set("size", String(Number(size)));
  }
  if (role !== null) {
    if (!ROLES.has(role)) return null;
    query.set("role", role);
  }
  if (active !== null) {
    if (active !== "true" && active !== "false") return null;
    query.set("active", active);
  }
  if (search !== null) {
    const trimmed = search.trim();
    if (trimmed.length === 0 || trimmed.length > 120 || /[\u0000-\u001f\u007f]/.test(trimmed)) {
      return null;
    }
    query.set("search", trimmed);
  }
  return query;
}

function bearer(token: string): Record<string, string> {
  return { Authorization: `Bearer ${token}` };
}

function notAvailable() {
  return NextResponse.json({ error: "Requested API route is not available" }, { status: 404 });
}

function safeAccountFailure(status: number): NextResponse {
  const messages: Record<number, string> = {
    400: "Invalid account request",
    401: "Authentication required",
    403: "Access denied",
    404: "Account not found",
    409: "The account change could not be completed",
  };
  const message = messages[status];
  return message
    ? NextResponse.json({ error: message }, { status })
    : NextResponse.json({ error: "Account service is unavailable" }, { status: 502 });
}

async function forward(
  path: string,
  init: RequestInit,
  query?: URLSearchParams,
): Promise<NextResponse> {
  try {
    const backendResponse = await requestBackend(path, init, query);
    if (!backendResponse.ok) {
      const response = safeAccountFailure(backendResponse.status);
      if (backendResponse.status === 401) {
        clearSessionCookie(response);
      }
      return response;
    }

    const contentType = backendResponse.headers.get("content-type");
    if (!contentType?.toLowerCase().includes("application/json")) {
      return NextResponse.json({ error: "Backend returned an invalid response" }, { status: 502 });
    }

    const response = new NextResponse(await backendResponse.text(), {
      status: backendResponse.status,
      headers: { "Content-Type": contentType },
    });
    response.headers.set("Cache-Control", "no-store");
    return response;
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503 },
      );
    }
    if (error instanceof BackendUnavailableError) {
      return NextResponse.json({ error: "Backend service is unavailable" }, { status: 503 });
    }
    throw error;
  }
}
