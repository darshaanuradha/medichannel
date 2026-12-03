import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  safeBackendFailure,
  stateChangingRequestError,
  noStoreJson,
  noStoreEmpty,
} from "@/lib/server-bff";

type RouteContext = {
  params: Promise<{ path: string[] }>;
};

export async function GET(request: NextRequest, context: RouteContext) {
  return forward(request, context, "GET");
}

export async function POST(request: NextRequest, context: RouteContext) {
  return forward(request, context, "POST");
}

export async function PUT(request: NextRequest, context: RouteContext) {
  return forward(request, context, "PUT");
}

export async function DELETE(request: NextRequest, context: RouteContext) {
  return forward(request, context, "DELETE");
}

async function forward(
  request: NextRequest,
  context: RouteContext,
  method: "GET" | "POST" | "PUT" | "DELETE",
) {
  const { path } = await context.params;
  if (!isAllowedCrudRequest(path, method) || request.nextUrl.search) {
    const response = NextResponse.json(
      { error: "Requested API route is not available" },
      { status: 404 },
    );
    response.headers.set("Cache-Control", "no-store");
    return response;
  }

  if (method !== "GET") {
    const csrfError = stateChangingRequestError(request);
    if (csrfError) {
      return csrfError;
    }
  }

  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const headers: Record<string, string> = {
    Authorization: `Bearer ${token}`,
  };
  let body: string | undefined;
  if (method === "POST" || method === "PUT") {
    if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
      return noStoreJson({ error: "JSON request body required" }, 415);
    }
    body = await request.text();
    // Three 4000-character clinical notes with JSON escaping can exceed 16 KB.
    if (body.length > 65_536) {
      return NextResponse.json({ error: "Request body is too large" }, { status: 413 });
    }
    headers["Content-Type"] = "application/json";
  }

  try {
    const backendResponse = await requestBackend(path.join("/"), {
      method,
      headers,
      body,
    });
    if (!backendResponse.ok) {
      const response = safeBackendFailure(backendResponse.status);
      if (backendResponse.status === 401) {
        clearSessionCookie(response);
      }
      return response;
    }

    if (backendResponse.status === 204) {
      return noStoreEmpty(204);
    }
    const responseBody = await backendResponse.text();
    const contentType = backendResponse.headers.get("content-type");
    if (!contentType?.toLowerCase().includes("application/json")) {
      return noStoreJson({ error: "Backend returned an invalid response" }, 502);
    }

    const response = new NextResponse(responseBody, {
      status: backendResponse.status,
      headers: { "Content-Type": contentType },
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
        { error: "Backend service is unavailable" },
        503,
      );
    }
    throw error;
  }
}

function isAllowedCrudRequest(
  path: string[],
  method: "GET" | "POST" | "PUT" | "DELETE",
): boolean {
  const collectionPath = path.length === 1 && path[0] === "crud-tests";
  const resourcePath = path.length === 2
    && path[0] === "crud-tests"
    && /^[1-9]\d{0,18}$/.test(path[1]);

  const doctorSessions = path.length === 2
    && path[0] === "doctor"
    && path[1] === "sessions";
  const doctorSessionAppointments = path.length === 4
    && path[0] === "doctor"
    && path[1] === "sessions"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "appointments";

  return (collectionPath && (method === "GET" || method === "POST"))
    || (resourcePath && (method === "GET" || method === "PUT" || method === "DELETE"))
    || ((doctorSessions || doctorSessionAppointments) && method === "GET")
    || (method === "POST" && isDoctorQueueAction(path))
    || (method === "GET" && isDoctorAppointmentResource(path))
    || (method === "GET" && isDoctorConsultationHistory(path))
    || (method === "PUT" && isDoctorAppointmentResource(path, "consultation"))
    || (method === "POST" && isDoctorAppointmentResource(path, "messages"));
}

// GET /doctor/sessions/{id}/appointments/{id}/consultation/history
function isDoctorConsultationHistory(path: string[]): boolean {
  return path.length === 7
    && path[0] === "doctor"
    && path[1] === "sessions"
    && isNumericId(path[2])
    && path[3] === "appointments"
    && isNumericId(path[4])
    && path[5] === "consultation"
    && path[6] === "history";
}

// /doctor/sessions/{id}/appointments/{id}/(consultation|messages)
function isDoctorAppointmentResource(path: string[], resource?: string): boolean {
  if (path.length !== 6 || path[0] !== "doctor" || path[1] !== "sessions") {
    return false;
  }
  const resourceOk = resource
    ? path[5] === resource
    : path[5] === "consultation" || path[5] === "messages";
  return resourceOk
    && isNumericId(path[2])
    && path[3] === "appointments"
    && isNumericId(path[4]);
}

// POST /doctor/sessions/{id}/(start|call-next|end) and
// POST /doctor/sessions/{id}/appointments/{id}/(arrive|complete|no-show).
function isDoctorQueueAction(path: string[]): boolean {
  if (path[0] !== "doctor" || path[1] !== "sessions" || !isNumericId(path[2])) {
    return false;
  }
  if (path.length === 4) {
    return ["start", "call-next", "end"].includes(path[3]);
  }
  return path.length === 6
    && path[3] === "appointments"
    && isNumericId(path[4])
    && ["arrive", "complete", "no-show"].includes(path[5]);
}

function isNumericId(value: string): boolean {
  return /^[1-9]\d{0,18}$/.test(value);
}
