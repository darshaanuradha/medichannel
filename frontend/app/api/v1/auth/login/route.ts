import { NextRequest, NextResponse } from "next/server";
import { isCurrentUser } from "@/lib/auth-contract";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  SESSION_COOKIE,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

const COOKIE_MAX_AGE_SECONDS = 15 * 60;

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const input: unknown = await request.json().catch(() => null);
  if (!isCredentials(input)) {
    return NextResponse.json({ error: "Invalid login request" }, { status: 400 });
  }

  try {
    const loginResponse = await requestBackend("auth/login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: input.email, password: input.password }),
    });
    if (!loginResponse.ok) {
      if (loginResponse.status === 401) {
        return NextResponse.json(
          { error: "Invalid email or password" },
          { status: 401 },
        );
      }
      if (loginResponse.status === 400) {
        return NextResponse.json(
          { error: "Invalid login request" },
          { status: 400 },
        );
      }
      return NextResponse.json(
        { error: "Authentication service is unavailable" },
        { status: 502 },
      );
    }

    const authResult: unknown = await loginResponse.json().catch(() => null);
    if (!isTokenResponse(authResult)) {
      return NextResponse.json(
        { error: "Authentication service returned an invalid response" },
        { status: 502 },
      );
    }

    const currentUserResponse = await requestBackend("auth/me", {
      headers: { Authorization: `Bearer ${authResult.token}` },
    });
    const currentUser: unknown = currentUserResponse.ok
      ? await currentUserResponse.json().catch(() => null)
      : null;
    const maxAge = tokenMaxAge(authResult.token);
    if (!isCurrentUser(currentUser) || maxAge < 1) {
      return NextResponse.json(
        { error: "Authentication service returned an invalid response" },
        { status: 502 },
      );
    }

    const response = NextResponse.json(currentUser);
    response.cookies.set(SESSION_COOKIE, authResult.token, {
      httpOnly: true,
      secure: process.env.NODE_ENV === "production",
      sameSite: "lax",
      path: "/",
      maxAge,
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
      return NextResponse.json(
        { error: "Authentication service is unavailable" },
        { status: 503 },
      );
    }
    throw error;
  }
}

function isCredentials(value: unknown): value is { email: string; password: string } {
  return !!value
    && typeof value === "object"
    && "email" in value
    && typeof value.email === "string"
    && "password" in value
    && typeof value.password === "string"
    && value.email.trim().length > 0
    && value.password.length > 0;
}

function isTokenResponse(value: unknown): value is { token: string } {
  return !!value
    && typeof value === "object"
    && "token" in value
    && typeof value.token === "string"
    && value.token.length > 0;
}

function tokenMaxAge(token: string): number {
  const parts = token.split(".");
  if (parts.length !== 3) {
    return 0;
  }

  try {
    const payload: unknown = JSON.parse(
      Buffer.from(parts[1], "base64url").toString("utf8"),
    );
    if (
      !payload
      || typeof payload !== "object"
      || !("exp" in payload)
      || typeof payload.exp !== "number"
      || !Number.isFinite(payload.exp)
    ) {
      return 0;
    }
    return Math.min(COOKIE_MAX_AGE_SECONDS, Math.floor(payload.exp - Date.now() / 1000));
  } catch {
    return 0;
  }
}
