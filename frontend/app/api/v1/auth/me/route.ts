import { NextRequest, NextResponse } from "next/server";
import { isCurrentUser } from "@/lib/auth-contract";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  clearSessionCookie,
  readSessionToken,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  const token = readSessionToken(request);
  if (!token) {
    return NextResponse.json({ error: "Authentication required" }, { status: 401 });
  }

  try {
    const backendResponse = await requestBackend("auth/me", {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (backendResponse.status === 401) {
      const response = NextResponse.json(
        { error: "Authentication required" },
        { status: 401 },
      );
      clearSessionCookie(response);
      return response;
    }
    if (!backendResponse.ok) {
      return NextResponse.json(
        { error: "Unable to verify the current session" },
        { status: 502 },
      );
    }

    const currentUser: unknown = await backendResponse.json().catch(() => null);
    if (!isCurrentUser(currentUser)) {
      return NextResponse.json(
        { error: "Authentication service returned an invalid response" },
        { status: 502 },
      );
    }

    const response = NextResponse.json(currentUser);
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
      return NextResponse.json(
        { error: "Authentication service is unavailable" },
        { status: 503 },
      );
    }
    throw error;
  }
}

