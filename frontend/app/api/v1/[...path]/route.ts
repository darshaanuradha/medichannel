import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requireManagerSession,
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
  const isManagerRoute = path[0] === "manager";

  let token: string | null = null;
  if (isManagerRoute) {
    const manager = await requireManagerSession(request);
    if (manager.response) {
      return manager.response;
    }
    token = manager.token;
  } else if (!isPublicSessionDiscovery) {
    token = readSessionToken(request);
    if (!token) {
      return noStoreJson({ error: "Authentication required" }, 401);
    }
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
    const bodylessManagerArrive = method === "PATCH"
      && path[0] === "manager"
      && path.length === 4
      && path[1] === "appointments"
      && /^[1-9]\d{0,18}$/.test(path[2])
      && path[3] === "arrive";
    const optionalBodyManagerSessionCancel = method === "PATCH"
      && path[0] === "manager"
      && path.length === 4
      && path[1] === "sessions"
      && /^[1-9]\d{0,18}$/.test(path[2])
      && path[3] === "cancel";
    const bodylessManagerFeedbackModeration = method === "PATCH"
      && path[0] === "manager"
      && path.length === 4
      && path[1] === "feedback"
      && /^[1-9]\d{0,18}$/.test(path[2])
      && (path[3] === "approve" || path[3] === "hide");
    const bodylessNotificationAck = method === "PATCH"
      && path[0] === "notifications"
      && ((path.length === 2 && path[1] === "read-all")
        || (path.length === 3 && /^[1-9]\d{0,18}$/.test(path[1]) && path[2] === "read"));
    const mustBeEmpty = bodylessCancellation
      || bodylessManagerArrive
      || bodylessManagerFeedbackModeration
      || bodylessNotificationAck;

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
    if (mustBeEmpty) {
      if (requestBody.length > 0) {
        return noStoreJson({ error: "This request must not include a body" }, 400);
      }
    } else if (optionalBodyManagerSessionCancel && requestBody.length === 0) {
      // Allow bodyless PATCH /api/v1/manager/sessions/{id}/cancel when no reason is supplied.
    } else {
      if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
        return noStoreJson({ error: "JSON request body required" }, 415);
      }
      if (requestBody.length === 0) {
        return noStoreJson({ error: "JSON request body required" }, 400);
      }
      body = requestBody;
      if (!isValidBookingBody(path, method, body)) {
        return noStoreJson({ error: "Invalid request body" }, 400);
      }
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
      if (backendResponse.status === 401 && !isManagerRoute) {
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

  const managerReferenceCollection = path.length === 2
    && path[0] === "manager"
    && (path[1] === "specialisations" || path[1] === "rooms" || path[1] === "doctors");
  const managerReferenceResource = path.length === 3
    && path[0] === "manager"
    && (path[1] === "specialisations" || path[1] === "rooms" || path[1] === "doctors")
    && /^[1-9]\d{0,18}$/.test(path[2]);
  const managerReferenceStatus = path.length === 4
    && path[0] === "manager"
    && (path[1] === "specialisations" || path[1] === "rooms" || path[1] === "doctors")
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "status";
  const managerEligibleDoctors = path.length === 3
    && path[0] === "manager"
    && path[1] === "doctors"
    && path[2] === "eligible-users";
  const managerSessionsCollection = path.length === 2
    && path[0] === "manager"
    && path[1] === "sessions";
  const managerSessionResource = path.length === 3
    && path[0] === "manager"
    && path[1] === "sessions"
    && /^[1-9]\d{0,18}$/.test(path[2]);
  const managerSessionAction = path.length === 4
    && path[0] === "manager"
    && path[1] === "sessions"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && (path[3] === "delay" || path[3] === "cancel");
  const managerAppointmentsCollection = path.length === 2
    && path[0] === "manager"
    && path[1] === "appointments";
  const managerWalkInAppointment = path.length === 3
    && path[0] === "manager"
    && path[1] === "appointments"
    && path[2] === "walk-in";
  const managerPatientSearch = path.length === 3
    && path[0] === "manager"
    && path[1] === "appointments"
    && path[2] === "patients";
  const managerAppointmentArrive = path.length === 4
    && path[0] === "manager"
    && path[1] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "arrive";
  const managerAppointmentPayment = path.length === 4
    && path[0] === "manager"
    && path[1] === "appointments"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "payment";
  const managerReports = path.length === 3
    && path[0] === "manager"
    && path[1] === "reports"
    && (path[2] === "daily-revenue"
      || path[2] === "doctor-load"
      || path[2] === "operational-summary");
  const managerNoticesCollection = path.length === 2
    && path[0] === "manager"
    && path[1] === "notices";
  const managerNoticeResource = path.length === 3
    && path[0] === "manager"
    && path[1] === "notices"
    && /^[1-9]\d{0,18}$/.test(path[2]);
  const managerNoticePublish = path.length === 4
    && path[0] === "manager"
    && path[1] === "notices"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && path[3] === "publish";
  const managerFeedbackCollection = path.length === 2
    && path[0] === "manager"
    && path[1] === "feedback";
  const managerFeedbackResource = path.length === 3
    && path[0] === "manager"
    && path[1] === "feedback"
    && /^[1-9]\d{0,18}$/.test(path[2]);
  const managerFeedbackAction = path.length === 4
    && path[0] === "manager"
    && path[1] === "feedback"
    && /^[1-9]\d{0,18}$/.test(path[2])
    && (path[3] === "approve" || path[3] === "hide");
  const notificationsCollection = path.length === 1 && path[0] === "notifications";
  const notificationsUnreadCount = path.length === 2
    && path[0] === "notifications"
    && path[1] === "unread-count";
  const notificationsReadAll = path.length === 2
    && path[0] === "notifications"
    && path[1] === "read-all";
  const notificationsMarkRead = path.length === 3
    && path[0] === "notifications"
    && /^[1-9]\d{0,18}$/.test(path[1])
    && path[2] === "read";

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
    || (method === "POST" && isDoctorAppointmentResource(path, "messages"))
    || (managerReferenceCollection && (method === "GET" || method === "POST"))
    || (managerReferenceResource && method === "PUT")
    || (managerReferenceStatus && method === "PATCH")
    || (managerEligibleDoctors && method === "GET")
    || (managerSessionsCollection && (method === "GET" || method === "POST"))
    || (managerSessionResource && method === "PUT")
    || (managerSessionAction && method === "PATCH")
    || (managerAppointmentsCollection && method === "GET")
    || (managerPatientSearch && method === "GET")
    || (managerWalkInAppointment && method === "POST")
    || (managerAppointmentArrive && method === "PATCH")
    || (managerAppointmentPayment && method === "POST")
    || (managerReports && method === "GET")
    || (managerNoticesCollection && (method === "GET" || method === "POST"))
    || (managerNoticeResource && (method === "PUT" || method === "DELETE"))
    || (managerNoticePublish && method === "PATCH")
    || (managerFeedbackCollection && method === "GET")
    || (managerFeedbackResource && method === "DELETE")
    || (managerFeedbackAction && method === "PATCH")
    || (notificationsCollection && method === "GET")
    || (notificationsUnreadCount && method === "GET")
    || (notificationsReadAll && method === "PATCH")
    || (notificationsMarkRead && method === "PATCH");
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
  const isManagerJsonBody = path[0] === "manager";
  if (!isBookingRequest && !isChatMessageRequest && !isFeedbackRequest && !isDoctorStatusRequest && !isManagerJsonBody) {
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
  if (isManagerJsonBody) {
    const isCancelSession = method === "PATCH"
      && path.length === 4
      && path[1] === "sessions"
      && path[3] === "cancel";
    return isCancelSession || Object.keys(value).length > 0;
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
  const safeErrorForwardPrefixes = new Set([
    "manager",
    "doctor",
    "appointments",
    "sessions",
    "notifications",
  ]);
  if (
    safeErrorForwardPrefixes.has(path[0] ?? "")
    && (backendResponse.status === 400
      || backendResponse.status === 404
      || backendResponse.status === 409)
  ) {
    const body: unknown = await backendResponse.clone().json().catch(() => null);
    if (
      body
      && typeof body === "object"
      && "error" in body
      && typeof body.error === "string"
      && body.error.trim().length > 0
      && body.error.trim().length <= 240
    ) {
      const sanitized: { error: string; fieldErrors?: Record<string, string> } = {
        error: body.error.trim(),
      };
      if (
        "fieldErrors" in body
        && body.fieldErrors
        && typeof body.fieldErrors === "object"
        && !Array.isArray(body.fieldErrors)
      ) {
        const fieldErrors: Record<string, string> = {};
        for (const [k, v] of Object.entries(body.fieldErrors as Record<string, unknown>)) {
          if (typeof v === "string" && v.trim().length > 0 && v.trim().length <= 240) {
            fieldErrors[k] = v.trim();
          }
        }
        if (Object.keys(fieldErrors).length > 0) {
          sanitized.fieldErrors = fieldErrors;
        }
      }
      return noStoreJson(sanitized, backendResponse.status);
    }
  }
  if (backendResponse.status >= 500 && path[0] !== "admin") {
    return noStoreJson(
      { error: "Service is temporarily unavailable" },
      backendResponse.status === 503 ? 503 : 502,
    );
  }
  return safeBackendFailure(backendResponse.status);
}
