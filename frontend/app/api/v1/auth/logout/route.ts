import { NextRequest } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearCsrfCookie,
  clearSessionCookie,
  noStoreEmpty,
  noStoreJson,
  readSessionToken,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const token = readSessionToken(request);
  if (!token) {
    const response = noStoreEmpty(204);
    clearSessionCookie(response);
    clearCsrfCookie(response);
    return response;
  }

  try {
    const backendResponse = await requestBackend("auth/logout", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}` },
    });
    if (backendResponse.status === 204 || backendResponse.status === 401) {
      const response = noStoreEmpty(204);
      clearSessionCookie(response);
      clearCsrfCookie(response);
      return response;
    }

    return noStoreJson(
      { error: "Unable to revoke the current session" },
      502,
    );
  } catch (error) {
    if (!(error instanceof BackendConfigurationError)
      && !(error instanceof BackendUnavailableError)) {
      throw error;
    }

    return noStoreJson(
      { error: error instanceof BackendConfigurationError
        ? "Server-side backend forwarding is not configured"
        : "Authentication service is unavailable" },
      503,
    );
  }
}
