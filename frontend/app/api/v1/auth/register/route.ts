import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
  stateChangingRequestError,
} from "@/lib/server-bff";

export async function POST(request: NextRequest) {
  const csrfError = stateChangingRequestError(request);
  if (csrfError) {
    return csrfError;
  }

  const input: unknown = await request.json().catch(() => null);
  if (!isCredentials(input)) {
    return NextResponse.json(
      { error: "Invalid registration request" },
      { status: 400 },
    );
  }

  try {
    const backendResponse = await requestBackend("auth/register", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: input.email, password: input.password }),
    });
    if (backendResponse.status === 201) {
      const response = NextResponse.json(
        { message: "Account created. Sign in to continue." },
        { status: 201 },
      );
      response.headers.set("Cache-Control", "no-store");
      return response;
    }
    if (backendResponse.status === 409) {
      return NextResponse.json(
        { error: "Registration could not be completed" },
        { status: 409 },
      );
    }
    if (backendResponse.status === 400) {
      return NextResponse.json(
        { error: "Invalid registration request" },
        { status: 400 },
      );
    }
    return NextResponse.json(
      { error: "Registration service is unavailable" },
      { status: 502 },
    );
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503 },
      );
    }
    if (error instanceof BackendUnavailableError) {
      return NextResponse.json(
        { error: "Registration service is unavailable" },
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
