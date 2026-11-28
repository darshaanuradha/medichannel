import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextResponse } from "next/server";

const ENVIRONMENT_KEYS = [
  "NODE_ENV",
  "MEDICHANNEL_BACKEND_URL",
  "MEDICHANNEL_DEMO_HTTP",
  "AUTH_COOKIE_SECURE",
] as const;

const DEMO_BACKEND_URL = "http://172.31.10.5:8080/api/v1";
const SECURE_BACKEND_URL = "https://172.31.10.5:8080/api/v1";
const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";

beforeEach(() => {
  vi.stubEnv("NODE_ENV", "test");
  vi.stubEnv("MEDICHANNEL_BACKEND_URL", LOCAL_BACKEND_URL);
  vi.stubEnv("MEDICHANNEL_DEMO_HTTP", "false");
  vi.stubEnv("AUTH_COOKIE_SECURE", "false");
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
    }],
    ["Secure cookies disabled without demo mode", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "false",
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
    }],
    ["malformed cookie security flag", {
      NODE_ENV: "production",
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "no",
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
    });

    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
  });

  it("rejects HTTP in production when demo mode is off", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: DEMO_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
    });

    expect(() => bff.backendUrl("auth/me")).toThrow(bff.BackendConfigurationError);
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

describe("shared cookie configuration", () => {
  it("sets Secure production cookie attributes and matching deletion attributes", async () => {
    const bff = await loadServerBff({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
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
