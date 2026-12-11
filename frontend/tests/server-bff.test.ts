import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest, NextResponse } from "next/server";

const ENVIRONMENT_KEYS = [
  "NODE_ENV",
  "MEDICHANNEL_BACKEND_URL",
  "MEDICHANNEL_DEMO_HTTP",
  "AUTH_COOKIE_SECURE",
  "MEDICHANNEL_PUBLIC_ORIGIN",
] as const;

const DEMO_BACKEND_URL = "http://172.31.10.5:8080/api/v1";
const SECURE_BACKEND_URL = "https://172.31.10.5:8080/api/v1";
const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const DEMO_PUBLIC_ORIGIN = "http://18.140.113.216";
const SECURE_PUBLIC_ORIGIN = "https://app.example.test";
const CSRF_TOKEN = "synthetic-csrf-token";

beforeEach(() => {
  vi.stubEnv("NODE_ENV", "test");
  vi.stubEnv("MEDICHANNEL_BACKEND_URL", LOCAL_BACKEND_URL);
  vi.stubEnv("MEDICHANNEL_DEMO_HTTP", "false");
  vi.stubEnv("AUTH_COOKIE_SECURE", "false");
  vi.stubEnv("MEDICHANNEL_PUBLIC_ORIGIN", "");
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.resetModules();
});

async function loadServerBff(
  overrides: Partial<Record<(typeof ENVIRONMENT_KEYS)[number], string | undefined>> = {},
) {
  for (const key of ENVIRONMENT_KEYS) {
    if (Object.hasOwn(overrides, key)) {
      const value = overrides[key];
      if (value === undefined) {
        delete process.env[key];
      } else {
        vi.stubEnv(key, value);
      }
    }
  }
  vi.resetModules();
  return import("@/lib/server-bff");
}

function setCookieHeaders(response: NextResponse): string[] {
  const headers = response.headers as Headers & { getSetCookie?: () => string[] };
  return headers.getSetCookie?.() ?? [response.headers.get("set-cookie") ?? ""];
}

type BffModule = Awaited<ReturnType<typeof loadServerBff>>;

function originRequest(
  bff: BffModule,
  origin: string | undefined,
  options: {
    cookieToken?: string;
    headerToken?: string;
    requestUrl?: string;
  } = {},
): NextResponse | null {
  const headers = new Headers({
    host: "internal-proxy:3000",
    "x-forwarded-host": "untrusted.example",
    "x-forwarded-proto": "https",
  });
  if (origin !== undefined) {
    headers.set("origin", origin);
  }
  if (options.cookieToken !== undefined) {
    headers.set("cookie", `${bff.CSRF_COOKIE}=${options.cookieToken}`);
  }
  if (options.headerToken !== undefined) {
    headers.set("x-csrf-token", options.headerToken);
  }

  return bff.stateChangingRequestError(new NextRequest(
    options.requestUrl ?? "http://internal-proxy:3000/api/v1/auth/register",
    { method: "POST", headers },
  ));
}

describe("backend URL configuration", () => {
  it("accepts only the local loopback backend in development", async () => {
    const bff = await loadServerBff();
    expect(bff.backendUrl("auth/login").href)
      .toBe("http://localhost:8080/api/v1/auth/login");
    expect(bff.backendUrl("crud-tests/12").href)
      .toBe("http://localhost:8080/api/v1/crud-tests/12");
  });

  it("accepts the exact HTTP backend only with both production demo flags", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: DEMO_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "true",
      AUTH_COOKIE_SECURE: "false",
      MEDICHANNEL_PUBLIC_ORIGIN: DEMO_PUBLIC_ORIGIN,
    });

    expect(bff.DEMO_HTTP_ENABLED).toBe(true);
    expect(bff.AUTH_COOKIE_SECURE).toBe(false);
    expect(bff.backendUrl("auth/me").href)
      .toBe(`${DEMO_BACKEND_URL}/auth/me`);
    expect(bff.SESSION_COOKIE).toBe("medichannel_session");
    expect(bff.CSRF_COOKIE).toBe("medichannel_csrf");
  });

  it("defaults production to Secure cookies and accepts only its approved HTTPS URL", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: undefined,
      AUTH_COOKIE_SECURE: undefined,
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });

    expect(bff.AUTH_COOKIE_SECURE).toBe(true);
    expect(bff.SESSION_COOKIE).toBe("__Host-medichannel_session");
    expect(bff.CSRF_COOKIE).toBe("__Host-medichannel_csrf");
    expect(bff.backendUrl("auth/me").href)
      .toBe(`${SECURE_BACKEND_URL}/auth/me`);
  });

  it.each([
    ["demo enabled without disabling Secure cookies", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "true",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    }],
    ["Secure cookies disabled without demo mode", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "false",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    }],
    ["demo mode enabled outside production", {
      NODE_ENV: "test",
      MEDICHANNEL_DEMO_HTTP: "true",
      AUTH_COOKIE_SECURE: "false",
    }],
    ["malformed demo flag", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "yes",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    }],
    ["malformed cookie security flag", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "no",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    }],
  ])("rejects contradictory settings: %s", async (_label, overrides) => {
    await expect(loadServerBff(overrides)).rejects.toThrow();
  });

  it.each([
    undefined,
    "",
    "/api/v1",
    "http://example.invalid:8080/api/v1",
    "http://172.31.10.6:8080/api/v1",
    "http://172.31.10.5:8081/api/v1",
    "http://172.31.10.5:8080/api/v1/extra",
    "http://172.31.10.5:8080/api/v1?x=1",
    "http://user:pass@172.31.10.5:8080/api/v1",
    "http://172.31.10.5:8080/api/v1#fragment",
  ])("rejects unapproved production backend URL %s", async (backendUrl) => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: backendUrl,
      MEDICHANNEL_DEMO_HTTP: "true",
      AUTH_COOKIE_SECURE: "false",
      MEDICHANNEL_PUBLIC_ORIGIN: DEMO_PUBLIC_ORIGIN,
    });

    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
  });

  it("rejects HTTP in production when demo mode is off", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: DEMO_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });

    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
  });

  it("accepts configurable cloud HTTPS backend URLs in production", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: "https://api.medichannel.onrender.com/api/v1",
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });

    expect(bff.backendUrl("auth/me").href)
      .toBe("https://api.medichannel.onrender.com/api/v1/auth/me");
  });

  it.each([
    "https://localhost:8080/api/v1",
    "https://127.0.0.1:8080/api/v1",
    "https://169.254.169.254/api/v1",
    "https://user:pass@api.medichannel.example/api/v1",
    "https://api.medichannel.example/api/v2",
    "https://api.medichannel.example/api/v1?x=1",
  ])("rejects unsafe production HTTPS backend URL %s", async (backendUrl) => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: backendUrl,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });

    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
  });

  it("caps public feedback page size to 50", async () => {
    const bff = await loadServerBff();
    expect(bff.isAllowedBackendQuery("public/feedback", new URLSearchParams("size=50"))).toBe(true);
    expect(bff.isAllowedBackendQuery("public/feedback", new URLSearchParams("size=51"))).toBe(false);
  });

  it.each([
    "/auth/me",
    "../auth/me",
    "auth/../crud-tests",
    "auth/%2e%2e/crud-tests",
    "https://example.invalid/auth/me",
    "crud-tests?query=1",
    "crud-tests#fragment",
    "unknown/endpoint",
  ])("rejects backend path escape or unapproved endpoint %s", async (path) => {
    const bff = await loadServerBff();
    expect(() => bff.backendUrl(path)).toThrow(bff.BackendConfigurationError);
  });

  it("fails closed when the backend URL is missing", async () => {
    const bff = await loadServerBff({ MEDICHANNEL_BACKEND_URL: undefined });
    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
  });

  it("uses no-store and manual redirects for backend requests", async () => {
    const bff = await loadServerBff();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response("{}", { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);

    await bff.requestBackend("auth/me");

    expect(fetchMock).toHaveBeenCalledOnce();
    const [, options] = fetchMock.mock.calls[0];
    expect(options).toMatchObject({ cache: "no-store", redirect: "manual" });
  });
});

describe("production request origin validation", () => {
  const demoConfiguration = {
    NODE_ENV: "production",
    MEDICHANNEL_BACKEND_URL: DEMO_BACKEND_URL,
    MEDICHANNEL_DEMO_HTTP: "true",
    AUTH_COOKIE_SECURE: "false",
    MEDICHANNEL_PUBLIC_ORIGIN: DEMO_PUBLIC_ORIGIN,
  };

  it("accepts the exact configured public origin behind a reverse proxy", async () => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error).toBeNull();
  });

  it("accepts a configured root slash but compares the canonical origin", async () => {
    const bff = await loadServerBff({
      ...demoConfiguration,
      MEDICHANNEL_PUBLIC_ORIGIN: `${DEMO_PUBLIC_ORIGIN}/`,
    });
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error).toBeNull();
  });

  it.each([
    ["different host", "http://other.example"],
    ["different scheme", "https://18.140.113.216"],
    ["different port", "http://18.140.113.216:8080"],
  ])("rejects a production origin with a %s", async (_label, origin) => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, origin, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(403);
  });

  it.each([
    ["missing", undefined],
    ["null", "null"],
    ["malformed", "not-an-origin"],
  ])("rejects a %s Origin header in production", async (_label, origin) => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, origin, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(403);
  });

  it("fails closed when the production public origin is missing", async () => {
    const bff = await loadServerBff({
      ...demoConfiguration,
      MEDICHANNEL_PUBLIC_ORIGIN: undefined,
    });
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(503);
    await expect(error?.json()).resolves.toEqual({
      error: "Request origin validation is not configured",
    });
  });

  it.each([
    ["a non-root path", "http://18.140.113.216/auth"],
    ["a query string", "http://18.140.113.216/?next=/auth"],
    ["a fragment", "http://18.140.113.216/#auth"],
    ["credentials", "http://user:pass@18.140.113.216"],
    ["a malformed URL", "not-an-origin"],
    ["an unsupported protocol", "ftp://18.140.113.216"],
  ])("rejects a configured public origin containing %s", async (_label, publicOrigin) => {
    const bff = await loadServerBff({
      ...demoConfiguration,
      MEDICHANNEL_PUBLIC_ORIGIN: publicOrigin,
    });
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(503);
  });

  it("requires HTTPS for production outside the HTTP demo", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: DEMO_PUBLIC_ORIGIN,
    });
    const error = originRequest(bff, SECURE_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(503);
  });

  it("rejects an HTTP request origin in Secure production", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });
    const error = originRequest(bff, "http://app.example.test", {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(403);
  });

  it("continues to accept the request URL origin in local development", async () => {
    const bff = await loadServerBff();
    const error = originRequest(bff, "http://localhost:3000", {
      cookieToken: CSRF_TOKEN,
      headerToken: CSRF_TOKEN,
      requestUrl: "http://localhost:3000/api/v1/auth/register",
    });

    expect(error).toBeNull();
  });

  it("still rejects a valid production origin when the CSRF cookie is missing", async () => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      headerToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(403);
    await expect(error?.json()).resolves.toEqual({
      error: "Invalid request security token",
    });
  });

  it("still rejects a valid production origin when the CSRF header is missing", async () => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
    });

    expect(error?.status).toBe(403);
    await expect(error?.json()).resolves.toEqual({
      error: "Invalid request security token",
    });
  });

  it("still rejects a valid production origin when CSRF tokens mismatch", async () => {
    const bff = await loadServerBff(demoConfiguration);
    const error = originRequest(bff, DEMO_PUBLIC_ORIGIN, {
      cookieToken: CSRF_TOKEN,
      headerToken: "different-synthetic-token",
    });

    expect(error?.status).toBe(403);
    await expect(error?.json()).resolves.toEqual({
      error: "Invalid request security token",
    });
  });
});

describe("Retry-After validation", () => {
  it.each([
    ["1", "1"],
    ["3600", "3600"],
  ])("preserves valid integer seconds %s", async (value, expected) => {
    const bff = await loadServerBff();
    expect(bff.validRetryAfter(new Response(null, {
      status: 429,
      headers: { "Retry-After": value },
    }))).toBe(expected);
  });

  it.each([
    "0",
    "-1",
    "1.5",
    "abc",
    "3601",
    "99999999999",
    "Wed, 21 Oct 2015 07:28:00 GMT",
  ])("omits invalid Retry-After %s", async (value) => {
    const bff = await loadServerBff();
    expect(bff.validRetryAfter(new Response(null, {
      status: 429,
      headers: { "Retry-After": value },
    }))).toBeNull();
  });
});

describe("shared cookie configuration", () => {
  it("sets Secure production cookie attributes and matching deletion attributes", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });
    const response = new NextResponse(null);
    bff.clearSessionCookie(response);
    bff.clearCsrfCookie(response);

    const cookies = setCookieHeaders(response);
    expect(cookies).toHaveLength(2);
    expect(cookies[0]).toContain("__Host-medichannel_session=");
    expect(cookies[0]).toMatch(/;\s*Secure/i);
    expect(cookies[0]).toMatch(/;\s*HttpOnly/i);
    expect(cookies[1]).toContain("__Host-medichannel_csrf=");
    expect(cookies[1]).toMatch(/;\s*Secure/i);
    expect(cookies[1]).not.toMatch(/;\s*HttpOnly/i);
    for (const cookie of cookies) {
      expect(cookie).toMatch(/;\s*Path=\//i);
      expect(cookie).toMatch(/;\s*SameSite=Lax/i);
      expect(cookie).toMatch(/;\s*Max-Age=0/i);
      expect(cookie).not.toMatch(/;\s*Domain=/i);
    }
  });

  it("uses non-Secure development cookie names and preserves distinct HttpOnly behavior", async () => {
    const bff = await loadServerBff();
    const session = bff.sessionCookieOptions(900);
    const csrf = bff.csrfCookieOptions(3600);

    expect(bff.AUTH_COOKIE_SECURE).toBe(false);
    expect(bff.SESSION_COOKIE).toBe("medichannel_session");
    expect(bff.CSRF_COOKIE).toBe("medichannel_csrf");
    expect(session).toMatchObject({
      httpOnly: true,
      secure: false,
      sameSite: "lax",
      path: "/",
      maxAge: 900,
    });
    expect(csrf).toMatchObject({
      httpOnly: false,
      secure: false,
      sameSite: "lax",
      path: "/",
      maxAge: 3600,
    });
    expect(session).not.toHaveProperty("domain");
    expect(csrf).not.toHaveProperty("domain");
  });
});
