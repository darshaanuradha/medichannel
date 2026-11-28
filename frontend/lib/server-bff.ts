import { timingSafeEqual } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";

export const IS_PRODUCTION = process.env.NODE_ENV === "production";
export const SESSION_COOKIE = IS_PRODUCTION
  ? "__Host-medichannel_session"
  : "medichannel_session";
export const CSRF_COOKIE = IS_PRODUCTION
  ? "__Host-medichannel_csrf"
  : "medichannel_csrf";
export const CSRF_HEADER = "x-csrf-token";

export class BackendConfigurationError extends Error {
  constructor() {
    super("The backend API URL is not configured for server-side forwarding");
  }
}

export class BackendUnavailableError extends Error {
  constructor() {
    super("The backend service is unavailable");
  }
}

export function backendUrl(path: string): URL {
  const configuredUrl = process.env.NEXT_PUBLIC_API_URL;
  if (!configuredUrl) {
    throw new BackendConfigurationError();
  }

  let baseUrl: URL;
  try {
    baseUrl = new URL(configuredUrl);
  } catch {
    throw new BackendConfigurationError();
  }

  const basePath = baseUrl.pathname.replace(/\/+$/, "");
  const isLoopback = baseUrl.hostname === "localhost"
    || baseUrl.hostname === "127.0.0.1"
    || baseUrl.hostname === "::1";
  if (
    !["https:", "http:"].includes(baseUrl.protocol)
    || basePath !== "/api/v1"
    || baseUrl.username
    || baseUrl.password
    || baseUrl.search
    || baseUrl.hash
    || (baseUrl.protocol === "http:" && (!isLoopback || process.env.NODE_ENV === "production"))
  ) {
    throw new BackendConfigurationError();
  }

  const normalizedPath = path.replace(/^\/+/, "");
  if (!normalizedPath || normalizedPath.split("/").some((part) => part === "." || part === "..")) {
    throw new BackendConfigurationError();
  }

  const root = new URL(`${basePath}/`, baseUrl.origin);
  return new URL(normalizedPath, root);
}

export async function requestBackend(
  path: string,
  init: RequestInit = {},
): Promise<Response> {
  let url: URL;
  try {
    url = backendUrl(path);
  } catch {
    throw new BackendConfigurationError();
  }

  try {
    return await fetch(url, {
      ...init,
      cache: "no-store",
      redirect: "manual",
    });
  } catch {
    throw new BackendUnavailableError();
  }
}

export function stateChangingRequestError(request: NextRequest): NextResponse | null {
  const origin = request.headers.get("origin");
  if (!origin || origin !== new URL(request.url).origin) {
    return NextResponse.json({ error: "Request origin is not allowed" }, { status: 403 });
  }

  const cookieToken = request.cookies.get(CSRF_COOKIE)?.value;
  const headerToken = request.headers.get(CSRF_HEADER);
  if (!cookieToken || !headerToken || !tokensMatch(cookieToken, headerToken)) {
    return NextResponse.json({ error: "Invalid request security token" }, { status: 403 });
  }

  return null;
}

export function readSessionToken(request: NextRequest): string | null {
  return request.cookies.get(SESSION_COOKIE)?.value ?? null;
}

export function clearSessionCookie(response: NextResponse): void {
  response.cookies.set(SESSION_COOKIE, "", {
    httpOnly: true,
    secure: IS_PRODUCTION,
    sameSite: "lax",
    path: "/",
    maxAge: 0,
  });
}

export function clearCsrfCookie(response: NextResponse): void {
  response.cookies.set(CSRF_COOKIE, "", {
    httpOnly: false,
    secure: IS_PRODUCTION,
    sameSite: "lax",
    path: "/",
    maxAge: 0,
  });
}

export function safeBackendFailure(status: number): NextResponse {
  if (status === 400) {
    return NextResponse.json({ error: "Invalid request" }, { status: 400 });
  }
  if (status === 401) {
    return NextResponse.json({ error: "Authentication required" }, { status: 401 });
  }
  if (status === 403) {
    return NextResponse.json({ error: "Access denied" }, { status: 403 });
  }
  if (status === 404) {
    return NextResponse.json({ error: "Requested resource was not found" }, { status: 404 });
  }
  if (status === 409) {
    return NextResponse.json({ error: "Registration could not be completed" }, { status: 409 });
  }

  return NextResponse.json({ error: "Authentication service is unavailable" }, { status: 502 });
}

function tokensMatch(left: string, right: string): boolean {
  const leftBytes = Buffer.from(left, "utf8");
  const rightBytes = Buffer.from(right, "utf8");
  return leftBytes.length > 0
    && leftBytes.length === rightBytes.length
    && timingSafeEqual(leftBytes, rightBytes);
}
