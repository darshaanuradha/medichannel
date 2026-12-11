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
  return AUTH_COOKIE_SECURE && isValidProductionHttpsBackendUrl(configuredUrl);
}

function isValidProductionHttpsBackendUrl(configuredUrl: string): boolean {
  if (
    !configuredUrl
    || configuredUrl !== configuredUrl.trim()
    || /[\u0000-\u001f]/.test(configuredUrl)
  ) {
    return false;
  }

  let parsed: URL;
  try {
    parsed = new URL(configuredUrl);
  } catch {
    return false;
  }

  if (
    parsed.protocol !== "https:"
    || parsed.pathname !== "/api/v1"
    || parsed.username
    || parsed.password
    || parsed.search
    || parsed.hash
    || !parsed.hostname
  ) {
    return false;
  }

  const host = parsed.hostname.toLowerCase();
  if (
    host === "localhost"
    || host.endsWith(".localhost")
    || host === "0.0.0.0"
    || host === "[::]"
    || host === "[::1]"
    || host === "::1"
    || host.startsWith("127.")
    || host.startsWith("169.254.")
    || host.startsWith("[fe80:")
    || host.startsWith("fe80:")
  ) {
    return false;
  }

  return true;
}

function isAllowedBackendPath(path: string): boolean {
  return /^(?:auth\/(?:login|register|me|logout|ws-token|activate-staff|first-login-password)|customers\/me\/(?:profile|dashboard)|public\/(?:specialisations|doctors|notices|feedback|availability\/stream|sessions\/[1-9]\d{0,18})|admin\/staff-accounts(?:\/[1-9]\d{0,18}\/activation-code)?|admin\/accounts(?:\/[1-9]\d{0,18}\/(?:activate|deactivate|unlock|reset-password))?|admin\/(?:audit-events|system-overview)|manager\/(?:specialisations(?:\/[1-9]\d{0,18}(?:\/status)?)?|rooms(?:\/[1-9]\d{0,18}(?:\/status)?)?|doctors(?:\/eligible-users|\/[1-9]\d{0,18}(?:\/status)?)?|sessions(?:\/[1-9]\d{0,18}(?:\/(?:delay|cancel))?)?|appointments(?:\/walk-in|\/patients|\/[1-9]\d{0,18}\/(?:arrive|payment))?|reports\/(?:daily-revenue|doctor-load|operational-summary)|notices(?:\/[1-9]\d{0,18}(?:\/publish)?)?|feedback(?:\/[1-9]\d{0,18}(?:\/(?:approve|hide))?)?)|notifications(?:\/(?:unread-count|read-all|[1-9]\d{0,18}\/read))?|crud-tests(?:\/[1-9]\d{0,18})?|sessions|appointments(?:\/me|\/[1-9]\d{0,18}\/(?:cancel|consultation|messages|feedback))?|doctor\/sessions(?:\/[1-9]\d{0,18}\/appointments|\/[1-9]\d{0,18}\/(?:start|call-next|end)|\/[1-9]\d{0,18}\/appointments\/[1-9]\d{0,18}\/(?:arrive|complete|no-show|consultation|consultation\/history|messages))?|doctor\/appointments\/[1-9]\d{0,18}\/status)$/.test(path);
}

export function backendWebSocketUrl(): string {
  const configuredWsUrl = process.env.MEDICHANNEL_WS_URL;
  if (configuredWsUrl !== undefined) {
    if (
      !configuredWsUrl
      || configuredWsUrl !== configuredWsUrl.trim()
      || /[\u0000-\u001f]/.test(configuredWsUrl)
    ) {
      throw new BackendConfigurationError();
    }
    let parsedWs: URL;
    try {
      parsedWs = new URL(configuredWsUrl);
    } catch {
      throw new BackendConfigurationError();
    }
    const requireWss = IS_PRODUCTION && !DEMO_HTTP_ENABLED;
    if (
      (requireWss && parsedWs.protocol !== "wss:")
      || (!requireWss && parsedWs.protocol !== "ws:" && parsedWs.protocol !== "wss:")
      || parsedWs.username
      || parsedWs.password
      || parsedWs.search
      || parsedWs.hash
    ) {
      throw new BackendConfigurationError();
    }
    return parsedWs.toString();
  }

  if (IS_PRODUCTION && DEMO_HTTP_ENABLED) {
    const publicOrigin = readProductionPublicOrigin();
    if (publicOrigin) {
      const parsedPublic = new URL(publicOrigin);
      const wsProtocol = parsedPublic.protocol === "https:" ? "wss:" : "ws:";
      return `${wsProtocol}//${parsedPublic.host}/ws`;
    }
    throw new BackendConfigurationError();
  }

  const baseApiUrl = backendUrl("auth/me");
  const wsProtocol = baseApiUrl.protocol === "https:" ? "wss:" : "ws:";
  return `${wsProtocol}//${baseApiUrl.host}/ws`;
}

function allowedBackendQueryKeys(path: string): Set<string> | null {
  if (path === "notifications") {
    return new Set(["unreadOnly", "page", "size"]);
  }
  if (path === "admin/staff-accounts") {
    return new Set(["page", "size", "status"]);
  }
  if (path === "admin/accounts") {
    return new Set(["page", "size", "role", "active", "search"]);
  }
  if (path === "admin/audit-events") {
    return new Set(["page", "size", "action", "actorId", "targetType", "targetId", "from", "to"]);
  }
  if (path === "manager/specialisations" || path === "manager/rooms") {
    return new Set(["page", "size", "active", "search"]);
  }
  if (path === "manager/doctors") {
    return new Set(["page", "size", "active", "specialisationId", "search"]);
  }
  if (path === "manager/sessions") {
    return new Set(["date", "doctorId", "roomId", "status", "page", "size"]);
  }
  if (path === "manager/appointments") {
    return new Set(["date", "sessionId", "status", "appointmentNumber", "page", "size"]);
  }
  if (path === "manager/appointments/patients") {
    return new Set(["q"]);
  }
  if (path === "manager/reports/daily-revenue"
    || path === "manager/reports/operational-summary") {
    return new Set(["fromDate", "toDate"]);
  }
  if (path === "manager/reports/doctor-load") {
    return new Set(["fromDate", "toDate", "doctorId"]);
  }
  if (path === "manager/notices") {
    return new Set(["page", "size", "published", "search"]);
  }
  if (path === "manager/feedback") {
    return new Set(["page", "size", "status", "doctorId"]);
  }
  if (path === "public/feedback") {
    return new Set(["doctorId", "page", "size"]);
  }
  if (path === "public/doctors") {
    return new Set(["name", "specialisation", "date", "sessionType", "page", "size", "sort"]);
  }
  if (path === "sessions") {
    return new Set(["doctorId", "specialisationId", "date", "type", "page", "size"]);
  }
  if (path === "appointments/me"
    || path === "doctor/sessions"
    || /^doctor\/sessions\/[1-9]\d{0,18}\/appointments$/.test(path)) {
    return new Set(["page", "size"]);
  }
  return null;
}

function isValidBookingQueryValue(key: string, value: string, path: string): boolean {
  if (key === "page") {
    return /^\d{1,9}$/.test(value);
  }
  if (key === "size") {
    const maxSize = path === "public/feedback" || path === "public/doctors" ? 50 : 100;
    return /^[1-9]\d{0,2}$/.test(value) && Number(value) <= maxSize;
  }
  if (key === "doctorId" || key === "specialisationId" || key === "roomId" || key === "sessionId") {
    return /^[1-9]\d{0,18}$/.test(value);
  }
  if (key === "appointmentNumber") {
    return /^[1-9]\d{0,8}$/.test(value);
  }
  if (key === "status") {
    if (path === "manager/appointments") {
      return value === "BOOKED"
        || value === "ARRIVED"
        || value === "IN_CONSULTATION"
        || value === "COMPLETED"
        || value === "NO_SHOW"
        || value === "CANCELLED";
    }
    if (path === "manager/feedback") {
      const normalized = value.toLowerCase();
      return normalized === "pending"
        || normalized === "approved"
        || normalized === "hidden"
        || normalized === "rejected";
    }
    return value === "OPEN"
      || value === "SCHEDULED"
      || value === "IN_PROGRESS"
      || value === "COMPLETED"
      || value === "CANCELLED";
  }
  if (key === "active" || key === "published" || key === "unreadOnly") {
    return value === "true" || value === "false";
  }
  if (key === "q") {
    return value.length <= 120 && !/[\u0000-\u001f\u007f]/.test(value);
  }
  if (key === "search") {
    return value.trim().length > 0 && value.trim().length <= 150;
  }
  if (key === "type" || key === "sessionType") {
    return value === "PHYSICAL" || value === "ONLINE";
  }
  if (key === "name") {
    return value.trim().length > 0 && value.trim().length <= 100;
  }
  if (key === "specialisation") {
    return value.trim().length > 0 && value.trim().length <= 150;
  }
  if (key === "sort") {
    return value === "name_asc"
      || value === "name_desc"
      || value === "fee_asc"
      || value === "fee_desc";
  }
  if (key === "date" || key === "fromDate" || key === "toDate") {
    const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
    if (!parts) {
      return false;
    }
    const date = new Date(Date.UTC(Number(parts[1]), Number(parts[2]) - 1, Number(parts[3])));
    return date.getUTCFullYear() === Number(parts[1])
      && date.getUTCMonth() === Number(parts[2]) - 1
      && date.getUTCDate() === Number(parts[3]);
  }
  return false;
}

const ADMIN_PASSTHROUGH_QUERY_PATHS = new Set([
  "admin/staff-accounts",
  "admin/accounts",
  "admin/audit-events",
]);

export function isAllowedBackendQuery(path: string, query?: URLSearchParams): boolean {
  if (!query || Array.from(query.keys()).length === 0) {
    return true;
  }
  const allowedKeys = allowedBackendQueryKeys(path);
  if (!allowedKeys) {
    return false;
  }
  const seen = new Set<string>();
  for (const [key, value] of query.entries()) {
    if (!allowedKeys.has(key) || !value || seen.has(key)) {
      return false;
    }
    if (!ADMIN_PASSTHROUGH_QUERY_PATHS.has(path) && !isValidBookingQueryValue(key, value, path)) {
      return false;
    }
    seen.add(key);
  }
  return true;
}

export async function requestBackend(
  path: string,
  init: RequestInit = {},
  query?: URLSearchParams,
): Promise<Response> {
  let url: URL;
  try {
    url = backendUrl(path);
    if (!isAllowedBackendQuery(path, query)) {
      throw new BackendConfigurationError();
    }
    if (query && Array.from(query.keys()).length > 0) {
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
      return noStoreJson(
        { error: "Request origin validation is not configured" },
        503,
      );
    }
    throw error;
  }
  if (!origin || origin !== expectedOrigin) {
    return noStoreJson({ error: "Request origin is not allowed" }, 403);
  }

  const cookieToken = request.cookies.get(CSRF_COOKIE)?.value;
  const headerToken = request.headers.get(CSRF_HEADER);
  if (!cookieToken || !headerToken || !tokensMatch(cookieToken, headerToken)) {
    return noStoreJson({ error: "Invalid request security token" }, 403);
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

export function noStoreJson(body: unknown, status: number, headers?: HeadersInit): NextResponse {
  const response = NextResponse.json(body, { status, headers });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

export function noStoreEmpty(status: number, headers?: HeadersInit): NextResponse {
  const response = new NextResponse(null, { status, headers });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

export async function readBoundedRequestBytes(
  request: NextRequest,
  maximumBytes: number,
): Promise<{ bytes: Uint8Array } | { error: NextResponse }> {
  const contentLength = request.headers.get("content-length");
  if (contentLength !== null) {
    if (!/^\d+$/.test(contentLength)) {
      return {
        error: noStoreJson({ error: "Invalid request body length" }, 400),
      };
    }
    if (Number(contentLength) > maximumBytes) {
      return {
        error: noStoreJson({ error: "Request body is too large" }, 413),
      };
    }
  }

  if (!request.body) {
    return { bytes: new Uint8Array() };
  }

  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let totalBytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      if (value) {
        totalBytes += value.byteLength;
        if (totalBytes > maximumBytes) {
          try {
            await reader.cancel();
          } catch {
            // Overflow is authoritative; cancellation failure must not change 413.
          }
          return {
            error: noStoreJson({ error: "Request body is too large" }, 413),
          };
        }
        chunks.push(value);
      }
    }
  } catch {
    await reader.cancel().catch(() => undefined);
    return {
      error: noStoreJson({ error: "Unable to read request body" }, 400),
    };
  }

  const bytes = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return { bytes };
}

export function unsupportedMethod(): NextResponse {
  return noStoreEmpty(405);
}

export function validRetryAfter(response: Response): string | null {
  const value = response.headers.get("retry-after");
  if (!value || !/^[1-9]\d*$/.test(value)) {
    return null;
  }
  const seconds = Number(value);
  return Number.isSafeInteger(seconds) && seconds <= 3600 ? value : null;
}

export async function requireAdminSession(
  request: NextRequest,
): Promise<{ token: string; response?: undefined } | { token?: undefined; response: NextResponse }> {
  return requireRoleSession(request, "ADMIN");
}

export async function requireManagerSession(
  request: NextRequest,
): Promise<{ token: string; response?: undefined } | { token?: undefined; response: NextResponse }> {
  return requireRoleSession(request, "MANAGER");
}

async function requireRoleSession(
  request: NextRequest,
  expectedRole: "ADMIN" | "MANAGER",
): Promise<{ token: string; response?: undefined } | { token?: undefined; response: NextResponse }> {
  const token = readSessionToken(request);
  if (!token) {
    return { response: noStoreJson({ error: "Authentication required" }, 401) };
  }

  try {
    const currentUserResponse = await requestBackend("auth/me", {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (currentUserResponse.status === 401) {
      const response = noStoreJson({ error: "Authentication required" }, 401);
      clearSessionCookie(response);
      return { response };
    }
    if (currentUserResponse.status === 503) {
      return { response: noStoreJson(
        { error: "Authentication service is unavailable" },
        503,
      ) };
    }
    if (!currentUserResponse.ok) {
      return { response: noStoreJson(
        { error: "Unable to verify the current session" },
        currentUserResponse.status === 403 ? 403 : 502,
      ) };
    }

    const currentUser: unknown = await currentUserResponse.json().catch(() => null);
    if (
      !currentUser
      || typeof currentUser !== "object"
      || !("role" in currentUser)
      || currentUser.role !== expectedRole
    ) {
      return { response: noStoreJson({ error: "Access denied" }, 403) };
    }
    return { token };
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return { response: noStoreJson(
        { error: "Server-side backend forwarding is not configured" },
        503,
      ) };
    }
    if (error instanceof BackendUnavailableError) {
      return { response: noStoreJson(
        { error: "Authentication service is unavailable" },
        503,
      ) };
    }
    throw error;
  }
}

export function safeBackendFailure(
  status: number,
  retryAfter: string | null = null,
  serviceLabel = "Staff account operation",
): NextResponse {
  if (status === 400) {
    return noStoreJson({ error: "Invalid request" }, 400);
  }
  if (status === 401) {
    return noStoreJson({ error: "Authentication required" }, 401);
  }
  if (status === 403) {
    return noStoreJson({ error: "Access denied" }, 403);
  }
  if (status === 404) {
    return noStoreJson({ error: "Requested resource was not found" }, 404);
  }
  if (status === 409) {
    return noStoreJson({ error: "Request could not be completed" }, 409);
  }
  if (status === 429) {
    const headers = retryAfter ? { "Retry-After": retryAfter } : undefined;
    return noStoreJson({ error: "Too many requests" }, 429, headers);
  }
  if (status === 503) {
    return noStoreJson({ error: `${serviceLabel} is temporarily unavailable` }, 503);
  }

  return noStoreJson({ error: `${serviceLabel} is unavailable` }, 502);
}

function tokensMatch(left: string, right: string): boolean {
  const leftBytes = Buffer.from(left, "utf8");
  const rightBytes = Buffer.from(right, "utf8");
  return leftBytes.length > 0
    && leftBytes.length === rightBytes.length
    && timingSafeEqual(leftBytes, rightBytes);
}
