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
    if (body.length > 16_384) {
      return noStoreJson({ error: "Request body is too large" }, 413);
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

  return (collectionPath && (method === "GET" || method === "POST"))
    || (resourcePath && (method === "GET" || method === "PUT" || method === "DELETE"));
}
