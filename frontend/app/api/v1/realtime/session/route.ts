import { NextRequest } from "next/server";
import { isCurrentUser } from "@/lib/auth-contract";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  backendWebSocketUrl,
  clearSessionCookie,
  noStoreJson,
  readSessionToken,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }

  try {
    const backendResponse = await requestBackend("auth/me", {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (backendResponse.status === 401) {
      const response = noStoreJson({ error: "Authentication required" }, 401);
      clearSessionCookie(response);
      return response;
    }
    if (!backendResponse.ok) {
      return noStoreJson(
        { error: "Unable to verify the current session" },
        502,
      );
    }

    const currentUser: unknown = await backendResponse.json().catch(() => null);
    if (!isCurrentUser(currentUser)) {
      return noStoreJson(
        { error: "Authentication service returned an invalid response" },
        502,
      );
    }

    const numericUserId = Number(currentUser.userId);
    if (!Number.isSafeInteger(numericUserId) || numericUserId <= 0) {
      return noStoreJson(
        { error: "Authentication service returned an invalid response" },
        502,
      );
    }

    const wsTokenResponse = await requestBackend("auth/ws-token", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}` },
    });
    if (wsTokenResponse.status === 401) {
      const response = noStoreJson({ error: "Authentication required" }, 401);
      clearSessionCookie(response);
      return response;
    }
    const wsTokenBody: unknown = wsTokenResponse.ok
      ? await wsTokenResponse.json().catch(() => null)
      : null;
    const wsToken =
      wsTokenBody
      && typeof wsTokenBody === "object"
      && "token" in wsTokenBody
      && typeof wsTokenBody.token === "string"
      && wsTokenBody.token.length > 0
        ? wsTokenBody.token
        : null;
    if (!wsToken) {
      return noStoreJson(
        { error: "Unable to establish realtime session" },
        502,
      );
    }

    return noStoreJson(
      {
        wsUrl: backendWebSocketUrl(),
        token: wsToken,
        userId: numericUserId,
        role: currentUser.role,
      },
      200,
    );
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      );
    }
    if (error instanceof BackendUnavailableError) {
      return noStoreJson(
        { error: "Authentication service is unavailable" },
        503,
      );
    }
    throw error;
  }
}
