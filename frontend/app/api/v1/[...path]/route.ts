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
  isAllowedBackendQuery,
  readBoundedRequestBytes,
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

export async function PATCH(request: NextRequest, context: RouteContext) {
  return forward(request, context, "PATCH");
}

async function forward(
  request: NextRequest,
  context: RouteContext,
  method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE",
) {
  const { path } = await context.params;
  const backendPath = path.join("/");
  if (
    !isAllowedApiRequest(path, method)
    || !isAllowedBackendQuery(backendPath, request.nextUrl.searchParams)
  ) {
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

  const isPublicSessionDiscovery = method === "GET"
    && path.length === 1
    && path[0] === "sessions";
  const token = readSessionToken(request);
  if (!token && !isPublicSessionDiscovery) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const headers: Record<string, string> = {};
  if (token && !isPublicSessionDiscovery) {
    headers.Authorization = `Bearer ${token}`;
  }
  let body: string | undefined;
  if (method === "POST" || method === "PUT" || method === "PATCH") {
    const bodylessCancellation = method === "POST"
      && path[0] === "appointments"
      && path.length === 3
      && path[2] === "cancel";
    if (!bodylessCancellation
      && !request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
      return noStoreJson({ error: "JSON request body required" }, 415);
    }
    const maxBytes = path[0] === "doctor" ? 65_536 : 16_384;
    const bodyResult = await readBoundedRequestBytes(request, maxBytes);
    if ("error" in bodyResult) {
      return bodyResult.error;
    }
    let requestBody: string;
    try {
      requestBody = new TextDecoder("utf-8", { fatal: true }).decode(bodyResult.bytes);
    } catch {
      return noStoreJson({ error: "Request body is not valid UTF-8" }, 400);
    }
    if (bodylessCancellation) {
      if (requestBody.length > 0) {
        return noStoreJson({ error: "This request must not include a body" }, 400);
      }
    } else {
      if (requestBody.length === 0) {
        return noStoreJson({ error: "JSON request body required" }, 400);
      }
      body = requestBody;
      if (!isValidBookingBody(path, method, body)) {
        return noStoreJson({ error: "Invalid request body" }, 400);
      }
    }
    if (!bodylessCancellation) {
      headers["Content-Type"] = "application/json";
    }
  }

  try {
    const backendResponse = await requestBackend(backendPath, {
      method,
      headers,
      body,
    }, request.nextUrl.searchParams);
    if (!backendResponse.ok) {
      const response = await safeBookingFailure(
        backendResponse,
        path,
      );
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

function isAllowedApiRequest(
  path: string[],
  method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE",
): boolean {
  const collectionPath = path.length === 1 && path[0] === "crud-tests";
  const resourcePath = path.length === 2
    && path[0] === "crud-tests"
    && /^[1-9]\d{0,18}$/.test(path[1]);

  const sessionsPath = path.length === 1 && path[0] === "sessions";
  const appointmentsPath = path.length === 1 && path[0] === "appointments";
  const appointmentHistoryPath = path.length === 2
    && path[0] === "appointments"
    && path[1] === "me";
  const cancellationPath = path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "cancel";
  const consultationPath = path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "consultation";
  const messagesPath = path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "messages";
  const feedbackPath = path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "feedback";
  const doctorSessions = path.length === 2
    && path[0] === "doctor"
    && path[1] === "sessions";
  const doctorSessionAppointments = path.length === 4
    && path[0] === "doctor"
    && path[1] === "sessions"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "appointments";
  const doctorStatusPath = path.length === 4
    && path[0] === "doctor"
    && path[1] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "status";

  return (collectionPath && (method === "GET" || method === "POST"))
    || (resourcePath && (method === "GET" || method === "PUT" || method === "DELETE"))
    || (sessionsPath && method === "GET")
    || (appointmentsPath && method === "POST")
    || (appointmentHistoryPath && method === "GET")
    || (cancellationPath && method === "POST")
    || (consultationPath && method === "GET")
    || (messagesPath && (method === "GET" || method === "POST"))
    || (feedbackPath && (method === "GET" || method === "POST"))
    || ((doctorSessions || doctorSessionAppointments) && method === "GET")
    || (doctorStatusPath && method === "PATCH")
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

function isValidBookingBody(
  path: string[],
  method: "POST" | "PUT" | "PATCH",
  body: string,
): boolean {
  const isBookingRequest = method === "POST"
    && path.length === 1
    && path[0] === "appointments";
  const isChatMessageRequest = method === "POST"
    && path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "messages";
  const isFeedbackRequest = method === "POST"
    && path.length === 3
    && path[0] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "feedback";
  const isDoctorStatusRequest = method === "PATCH"
    && path.length === 4
    && path[0] === "doctor"
    && path[1] === "appointments"
    && path[3] === "status";
  if (!isBookingRequest && !isChatMessageRequest && !isFeedbackRequest && !isDoctorStatusRequest) {
    return true;
  }

  let value: unknown;
  try {
    value = JSON.parse(body);
  } catch {
    return false;
  }
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  const request = value as Record<string, unknown>;
  const keys = Object.keys(request);
  if (isBookingRequest) {
    return keys.length === 2
      && keys.every((key) => key === "sessionId" || key === "reason")
      && typeof request.sessionId === "number"
      && Number.isSafeInteger(request.sessionId)
      && request.sessionId > 0
      && typeof request.reason === "string"
      && request.reason.trim().length >= 3
      && request.reason.trim().length <= 500;
  }
  if (isChatMessageRequest) {
    return keys.length === 1
      && keys[0] === "message"
      && typeof request.message === "string"
      && request.message.trim().length > 0
      && request.message.trim().length <= 1000;
  }
  if (isFeedbackRequest) {
    return keys.length >= 1
      && keys.length <= 2
      && keys.every((key) => key === "rating" || key === "comment")
      && typeof request.rating === "number"
      && Number.isSafeInteger(request.rating)
      && request.rating >= 1
      && request.rating <= 5
      && (request.comment === undefined
        || request.comment === null
        || (typeof request.comment === "string" && request.comment.trim().length <= 1000));
  }
  return keys.length === 1
    && keys[0] === "status"
    && (request.status === "NO_SHOW"
      || request.status === "IN_CONSULTATION"
      || request.status === "COMPLETED");
}

async function safeBookingFailure(
  backendResponse: Response,
  path: string[],
): Promise<NextResponse> {
  const isCustomerAppointmentRoute = path[0] === "appointments"
    && (path.length === 1
      || (path.length === 2 && path[1] === "me")
      || (path.length === 3 && path[2] === "cancel"));
  if (backendResponse.status === 409 && isCustomerAppointmentRoute) {
    const body: unknown = await backendResponse.clone().json().catch(() => null);
    if (
      body
      && typeof body === "object"
      && "error" in body
      && body.error === "Customer profile is not available"
    ) {
      return noStoreJson({
        error: "Your account has no linked customer profile. Booking and appointment history are unavailable until the clinic creates one. This page cannot create a patient profile.",
      }, 409);
    }
  }
  return safeBackendFailure(backendResponse.status);
}
