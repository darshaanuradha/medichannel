import { NextRequest, NextResponse } from "next/server";
import {
  extractProfilePayload,
  isCustomerProfile,
  sanitizeProfileFieldErrors,
  validateProfileFields,
} from "@/lib/profile-validation";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  try {
    const backendResponse = await requestBackend("customers/me/profile", {
      method: "GET",
      headers: {
        Authorization: `Bearer ${token}`,
      },
    });
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!isCustomerProfile(body)) {
        return noStoreJson({ error: "Profile service returned an invalid response" }, 502);
      }
      return noStoreJson(
        {
          fullName: body.fullName,
          nic: body.nic,
          dateOfBirth: body.dateOfBirth,
          gender: body.gender,
          phone: body.phone,
          email: body.email,
          address: body.address,
        },
        200,
      );
    }
    return handleUpstreamError(backendResponse);
  } catch (error) {
    return handleTransportError(error);
  }
}

export async function PUT(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  const input: unknown = await request.json().catch(() => null);
  const payload = extractProfilePayload(input);
  if (!payload) {
    return noStoreJson({ error: "Invalid profile request" }, 400);
  }

  const validationErrors = validateProfileFields(payload);
  if (Object.keys(validationErrors).length > 0) {
    return noStoreJson(
      {
        error: "Invalid profile request",
        fieldErrors: validationErrors,
      },
      400,
    );
  }

  try {
    const backendResponse = await requestBackend("customers/me/profile", {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(payload),
    });
    if (backendResponse.status === 200) {
      const body: unknown = await backendResponse.json().catch(() => null);
      if (!isCustomerProfile(body)) {
        return noStoreJson({ error: "Profile service returned an invalid response" }, 502);
      }
      return noStoreJson(
        {
          fullName: body.fullName,
          nic: body.nic,
          dateOfBirth: body.dateOfBirth,
          gender: body.gender,
          phone: body.phone,
          email: body.email,
          address: body.address,
        },
        200,
      );
    }
    return handleUpstreamError(backendResponse);
  } catch (error) {
    return handleTransportError(error);
  }
}

async function handleUpstreamError(backendResponse: Response): Promise<NextResponse> {
  if (backendResponse.status === 401) {
    const response = noStoreJson({ error: "Authentication required" }, 401);
    clearSessionCookie(response);
    return response;
  }
  if (backendResponse.status === 403) {
    return noStoreJson({ error: "Access denied" }, 403);
  }
  if (backendResponse.status === 404) {
    return noStoreJson({ error: "Customer profile was not found" }, 404);
  }
  if (backendResponse.status === 409) {
    return noStoreJson({ error: "Profile could not be updated" }, 409);
  }
  if (backendResponse.status === 400) {
    const backendBody: unknown = await backendResponse.json().catch(() => null);
    const fieldErrors =
      backendBody && typeof backendBody === "object" && "fieldErrors" in backendBody
        ? sanitizeProfileFieldErrors((backendBody as { fieldErrors: unknown }).fieldErrors)
        : undefined;
    return noStoreJson(
      fieldErrors
        ? { error: "Invalid profile request", fieldErrors }
        : { error: "Invalid profile request" },
      400,
    );
  }
  return noStoreJson({ error: "Profile service is unavailable" }, 502);
}

function handleTransportError(error: unknown): NextResponse {
  if (error instanceof BackendConfigurationError) {
    return noStoreJson({ error: "Server-side backend forwarding is not configured" }, 503);
  }
  if (error instanceof BackendUnavailableError) {
    return noStoreJson({ error: "Profile service is unavailable" }, 503);
  }
  throw error;
}

function noStoreJson(body: Record<string, unknown>, status: number): NextResponse {
  const response = NextResponse.json(body, { status });
  response.headers.set("Cache-Control", "no-store");
  return response;
}
