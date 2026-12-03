import { timingSafeEqual } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";

export class BackendConfigurationError extends Error {
  constructor() {
    super("Server-side backend or origin configuration is invalid");
  }
}

export class BackendUnavailableError extends Error {
  constructor() {
    super("The backend service is unavailable");
  }
}

export const IS_PRODUCTION = process.env.NODE_ENV === "production";
const DEMO_HTTP_BACKEND_URL = "http://172.31.10.5:8080/api/v1";
const SECURE_BACKEND_URL = "https://172.31.10.5:8080/api/v1";
const LOCAL_BACKEND_URLS = new Set([
  "http://localhost:8080/api/v1",
  "http://127.0.0.1:8080/api/v1",
  "http://[::1]:8080/api/v1",
]);

function readBooleanSetting(name: string, defaultValue: boolean): boolean {
  const value = process.env[name];
  if (value === undefined) {
    return defaultValue;
  }
  if (value === "true") {
    return true;
  }
  if (value === "false") {
    return false;
  }
  throw new BackendConfigurationError();
}

export const DEMO_HTTP_ENABLED = readBooleanSetting("MEDICHANNEL_DEMO_HTTP", false);
export const AUTH_COOKIE_SECURE = readBooleanSetting("AUTH_COOKIE_SECURE", IS_PRODUCTION);

if (
  (IS_PRODUCTION
    && ((DEMO_HTTP_ENABLED && AUTH_COOKIE_SECURE)
      || (!DEMO_HTTP_ENABLED && !AUTH_COOKIE_SECURE)))
  || (!IS_PRODUCTION && DEMO_HTTP_ENABLED)
) {
  throw new BackendConfigurationError();
}

function readProductionPublicOrigin(): string {
  const configuredOrigin = process.env.MEDICHANNEL_PUBLIC_ORIGIN;
  if (
    !configuredOrigin
    || configuredOrigin !== configuredOrigin.trim()
    || /[\u0000-\u001f]/.test(configuredOrigin)
  ) {
    throw new BackendConfigurationError();
  }

  let parsedOrigin: URL;
  try {
    parsedOrigin = new URL(configuredOrigin);
  } catch {
    throw new BackendConfigurationError();
  }

  const requiredProtocol = DEMO_HTTP_ENABLED && !AUTH_COOKIE_SECURE ? "http:" : "https:";
  if (
    parsedOrigin.protocol !== requiredProtocol
    || parsedOrigin.username
    || parsedOrigin.password
    || parsedOrigin.pathname !== "/"
    || parsedOrigin.search
    || parsedOrigin.hash
    || (configuredOrigin !== parsedOrigin.origin && configuredOrigin !== `${parsedOrigin.origin}/`)
  ) {
    throw new BackendConfigurationError();
  }

  return parsedOrigin.origin;
}

export const SESSION_COOKIE = AUTH_COOKIE_SECURE
  ? "__Host-medichannel_session"
  : "medichannel_session";
export const CSRF_COOKIE = AUTH_COOKIE_SECURE
  ? "__Host-medichannel_csrf"
  : "medichannel_csrf";
export const CSRF_HEADER = "x-csrf-token";

export function backendUrl(path: string): URL {
  const configuredUrl = process.env.MEDICHANNEL_BACKEND_URL;
  if (
    !configuredUrl
    || configuredUrl !== configuredUrl.trim()
    || /[\u0000-\u001f]/.test(configuredUrl)
    || !isAllowedBackendUrl(configuredUrl)
    || !isAllowedBackendPath(path)
  ) {
    throw new BackendConfigurationError();
  }

  let baseUrl: URL;
  try {
    baseUrl = new URL(configuredUrl);
  } catch {
    throw new BackendConfigurationError();
  }

  if (
    baseUrl.username
    || baseUrl.password
    || baseUrl.search
    || baseUrl.hash
    || baseUrl.pathname !== "/api/v1"
  ) {
    throw new BackendConfigurationError();
  }

  const root = new URL(`${baseUrl.pathname}/`, baseUrl.origin);
  const target = new URL(path, root);
  if (
    target.origin !== baseUrl.origin
    || target.pathname !== `${baseUrl.pathname}/${path}`
    || target.search
    || target.hash
  ) {
    throw new BackendConfigurationError();
  }
  return target;
}

function isAllowedBackendUrl(configuredUrl: string): boolean {
  if (!IS_PRODUCTION) {
    return !DEMO_HTTP_ENABLED && LOCAL_BACKEND_URLS.has(configuredUrl);
  }
  if (DEMO_HTTP_ENABLED) {
    return !AUTH_COOKIE_SECURE && configuredUrl === DEMO_HTTP_BACKEND_URL;
  }
  return AUTH_COOKIE_SECURE && configuredUrl === SECURE_BACKEND_URL;
}

function isAllowedBackendPath(path: string): boolean {
  return /^(?:auth\/(?:login|register|me|logout)|crud-tests(?:\/[1-9]\d{0,18})?)$/.test(path)
    // AD-05 (proposed — pending TL-04 review): ADMIN account administration paths.
    // AD-03 (proposed — pending TL-04 review): reset-password and first-login password change.
    || /^admin\/accounts(?:\/[1-9]\d{0,18}\/(?:activate|deactivate|reset-password))?$/.test(path)
    || path === "auth/first-login-password";
}

// AD-05 (proposed — pending TL-04 review): the only backend path that may carry a query string.
const QUERY_ALLOWED_BACKEND_PATH = "admin/accounts";

export async function requestBackend(
  path: string,
  init: RequestInit = {},
  query?: URLSearchParams,
): Promise<Response> {
  let url: URL;
  try {
    url = backendUrl(path);
    if (query && query.size > 0) {
      if (path !== QUERY_ALLOWED_BACKEND_PATH) {
        throw new BackendConfigurationError();
      }
      url.search = query.toString();
    }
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
  let expectedOrigin: string;
  try {
    expectedOrigin = IS_PRODUCTION
      ? readProductionPublicOrigin()
      : new URL(request.url).origin;
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Request origin validation is not configured" },
        { status: 503 },
      );
    }
    throw error;
  }
  if (!origin || origin !== expectedOrigin) {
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

export function sessionCookieOptions(maxAge: number) {
  return {
    httpOnly: true,
    secure: AUTH_COOKIE_SECURE,
    sameSite: "lax" as const,
    path: "/",
    maxAge,
  };
}

export function csrfCookieOptions(maxAge: number) {
  return {
    httpOnly: false,
    secure: AUTH_COOKIE_SECURE,
    sameSite: "lax" as const,
    path: "/",
    maxAge,
  };
}

export function clearSessionCookie(response: NextResponse): void {
  response.cookies.set(SESSION_COOKIE, "", sessionCookieOptions(0));
}

export function clearCsrfCookie(response: NextResponse): void {
  response.cookies.set(CSRF_COOKIE, "", csrfCookieOptions(0));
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
