import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

type EnvironmentKey =
  | "NODE_ENV"
  | "MEDICHANNEL_BACKEND_URL"
  | "MEDICHANNEL_DEMO_HTTP"
  | "AUTH_COOKIE_SECURE"
  | "MEDICHANNEL_PUBLIC_ORIGIN";
const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
const SESSION_TOKEN = "synthetic.session.token";
const USER = { userId: "7", role: "CUSTOMER" };
const SECURE_BACKEND_URL = "https://172.31.10.5:8080/api/v1";
const DEMO_PUBLIC_ORIGIN = "http://18.140.113.216";
const SECURE_PUBLIC_ORIGIN = "https://app.example.test";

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

async function loadRoutes(
  overrides: Partial<Record<EnvironmentKey, string>> = {},
) {
  for (const [key, value] of Object.entries(overrides)) {
    vi.stubEnv(key as EnvironmentKey, value);
  }
  vi.resetModules();
  const bff = await import("@/lib/server-bff");
  const [csrf, login, register, logout, me, crud] = await Promise.all([
    import("@/app/api/v1/auth/csrf/route"),
    import("@/app/api/v1/auth/login/route"),
    import("@/app/api/v1/auth/register/route"),
    import("@/app/api/v1/auth/logout/route"),
    import("@/app/api/v1/auth/me/route"),
    import("@/app/api/v1/[...path]/route"),
  ]);
  return { bff, csrf, login, register, logout, me, crud };
}

function request(
  path: string,
  method: string,
  options: {
    origin?: string;
    csrfCookie?: string;
    csrfHeader?: string;
    session?: string;
    body?: string;
    contentType?: string;
  } = {},
): NextRequest {
  const url = `http://localhost${path}`;
  const headers = new Headers();
  if (options.origin !== undefined) {
    headers.set("origin", options.origin);
  }
  const cookies = [
    options.csrfCookie === undefined ? undefined : `medichannel_csrf=${options.csrfCookie}`,
    options.session === undefined ? undefined : `medichannel_session=${options.session}`,
  ].filter(Boolean);
  if (cookies.length > 0) {
    headers.set("cookie", cookies.join("; "));
  }
  if (options.csrfHeader !== undefined) {
    headers.set("x-csrf-token", options.csrfHeader);
  }
  if (options.contentType !== undefined) {
    headers.set("content-type", options.contentType);
  }
  return new NextRequest(url, {
    method,
    headers,
    body: options.body,
  });
}

function validPost(path: string, body?: string, session?: string): NextRequest {
  return request(path, "POST", {
    origin: "http://localhost",
    csrfCookie: CSRF_TOKEN,
    csrfHeader: CSRF_TOKEN,
    session,
    body,
    contentType: body ? "application/json" : undefined,
  });
}

function responseWithJson(value: unknown, status = 200): Response {
  return new Response(JSON.stringify(value), {
    status,
    headers: { "content-type": "application/json" },
  });
}

function responseCookies(response: Response): string[] {
  const headers = response.headers as Headers & { getSetCookie?: () => string[] };
  return headers.getSetCookie?.() ?? [response.headers.get("set-cookie") ?? ""];
}

function tokenWithExpiry(secondsFromNow = 600): string {
  const payload = Buffer.from(JSON.stringify({
    exp: Math.floor(Date.now() / 1000) + secondsFromNow,
  })).toString("base64url");
  return `header.${payload}.signature`;
}

describe("authentication routes", () => {
  it("issues a readable CSRF cookie without calling the backend", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = routes.csrf.GET(request("/api/v1/auth/csrf", "GET"));
    const [csrfCookie] = responseCookies(response);
    const body = await response.json() as { csrfToken: string };

    expect(response.status).toBe(200);
    expect(body.csrfToken).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(csrfCookie).toContain("medichannel_csrf=");
    expect(csrfCookie).not.toMatch(/;\s*HttpOnly/i);
    expect(csrfCookie).toMatch(/;\s*SameSite=Lax/i);
    expect(csrfCookie).toMatch(/;\s*Path=\//i);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("uses non-Secure cookies only for the explicitly gated HTTP demo", async () => {
    const routes = await loadRoutes({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: "http://172.31.10.5:8080/api/v1",
      MEDICHANNEL_DEMO_HTTP: "true",
      AUTH_COOKIE_SECURE: "false",
      MEDICHANNEL_PUBLIC_ORIGIN: DEMO_PUBLIC_ORIGIN,
    });

    const response = routes.csrf.GET(request("/api/v1/auth/csrf", "GET"));
    const [csrfCookie] = responseCookies(response);

    expect(routes.bff.CSRF_COOKIE).toBe("medichannel_csrf");
    expect(csrfCookie).toContain("medichannel_csrf=");
    expect(csrfCookie).not.toMatch(/;\s*Secure/i);
    expect(csrfCookie).not.toMatch(/;\s*HttpOnly/i);
    expect(csrfCookie).toMatch(/;\s*SameSite=Lax/i);
    expect(csrfCookie).toMatch(/;\s*Path=\//i);
    expect(csrfCookie).not.toMatch(/;\s*Domain=/i);
  });

  it("rejects cross-origin and invalid double-submit CSRF requests before forwarding", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const crossOrigin = await routes.register.POST(request("/api/v1/auth/register", "POST", {
      origin: "http://attacker.invalid",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      body: JSON.stringify({ email: "test@example.invalid", password: "synthetic" }),
      contentType: "application/json",
    }));
    const mismatchedToken = await routes.register.POST(request("/api/v1/auth/register", "POST", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: "B".repeat(43),
      body: JSON.stringify({ email: "test@example.invalid", password: "synthetic" }),
      contentType: "application/json",
    }));
    const missingOrigin = await routes.register.POST(request("/api/v1/auth/register", "POST", {
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      body: JSON.stringify({ email: "test@example.invalid", password: "synthetic" }),
      contentType: "application/json",
    }));

    expect(crossOrigin.status).toBe(403);
    expect(mismatchedToken.status).toBe(403);
    expect(missingOrigin.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("registers after CSRF validation without creating a session cookie", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 201 }));
    vi.stubGlobal("fetch", fetchMock);

    const payload = {
      fullName: "Synthetic Patient",
      nic: "912345678v",
      dateOfBirth: "1991-05-14",
      gender: "female",
      phone: "0771234567",
      email: "test@example.invalid",
      address: "123 Synthetic Road, Colombo",
      password: "Synthetic-Password1",
      role: "ADMIN",
    };

    const response = await routes.register.POST(validPost(
      "/api/v1/auth/register",
      JSON.stringify(payload),
    ));

    expect(response.status).toBe(201);
    expect(await response.json()).toMatchObject({ message: "Account created. Sign in to continue." });
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).toHaveBeenCalledOnce();
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/auth/register`);
    const forwardedBody = JSON.parse(String(fetchMock.mock.calls[0][1]?.body)) as Record<string, string>;
    expect(forwardedBody).toEqual({
      fullName: "Synthetic Patient",
      nic: "912345678V",
      dateOfBirth: "1991-05-14",
      gender: "FEMALE",
      phone: "0771234567",
      email: "test@example.invalid",
      address: "123 Synthetic Road, Colombo",
      password: "Synthetic-Password1",
    });
    expect(forwardedBody).not.toHaveProperty("role");
    expect(responseCookies(response)).toEqual([]);
  });

  it("rejects invalid registration fields in the BFF with field-level errors before forwarding", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.register.POST(validPost(
      "/api/v1/auth/register",
      JSON.stringify({
        fullName: "A",
        nic: "12345",
        dateOfBirth: "2099-01-01",
        gender: "UNKNOWN",
        phone: "0112345678",
        email: "invalid-email",
        address: "123",
        password: "weak",
      }),
    ));
    const body = await response.json() as { error: string; fieldErrors: Record<string, string> };

    expect(response.status).toBe(400);
    expect(body.error).toBe("Invalid registration request");
    expect(body.fieldErrors).toMatchObject({
      fullName: expect.any(String),
      nic: expect.any(String),
      dateOfBirth: expect.any(String),
      gender: expect.any(String),
      phone: expect.any(String),
      email: expect.any(String),
      address: expect.any(String),
      password: expect.any(String),
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards sanitized backend field errors on 400 and generic conflict on 409", async () => {
    const routes = await loadRoutes();
    const validPayload = JSON.stringify({
      fullName: "Synthetic Patient",
      nic: "199123456789",
      dateOfBirth: "1991-05-14",
      gender: "MALE",
      phone: "0771234567",
      email: "test@example.invalid",
      address: "123 Synthetic Road, Colombo",
      password: "Synthetic-Password1",
    });
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson({
        error: "Invalid registration request",
        fieldErrors: { nic: "NIC must be valid", internalField: "should-be-stripped" },
      }, 400))
      .mockResolvedValueOnce(responseWithJson({ error: "Registration could not be completed" }, 409));
    vi.stubGlobal("fetch", fetchMock);

    const badRequest = await routes.register.POST(validPost("/api/v1/auth/register", validPayload));
    const conflict = await routes.register.POST(validPost("/api/v1/auth/register", validPayload));

    expect(badRequest.status).toBe(400);
    expect(await badRequest.json()).toEqual({
      error: "Invalid registration request",
      fieldErrors: { nic: "NIC must be valid" },
    });
    expect(conflict.status).toBe(409);
    expect(await conflict.json()).toEqual({
      error: "Registration could not be completed",
    });
  });

  it("logs in with a bounded session cookie and server-side token validation", async () => {
    const routes = await loadRoutes();
    const token = tokenWithExpiry();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson({ token }))
      .mockResolvedValueOnce(responseWithJson(USER));
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.login.POST(validPost(
      "/api/v1/auth/login",
      JSON.stringify({ email: "test@example.invalid", password: "synthetic" }),
    ));

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual(USER);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(String(fetchMock.mock.calls[1][0])).toBe(`${LOCAL_BACKEND_URL}/auth/me`);
    expect(new Headers(fetchMock.mock.calls[1][1]?.headers).get("authorization"))
      .toBe(`Bearer ${token}`);
    const [sessionCookie] = responseCookies(response);
    expect(sessionCookie).toContain("medichannel_session=");
    expect(sessionCookie).not.toMatch(/;\s*Secure/i);
    expect(sessionCookie).toMatch(/;\s*HttpOnly/i);
    expect(sessionCookie).toMatch(/;\s*SameSite=Lax/i);
    expect(sessionCookie).toMatch(/;\s*Path=\//i);
    expect(sessionCookie).not.toMatch(/;\s*Domain=/i);
    const cookieMaxAge = Number(sessionCookie.match(/;\s*Max-Age=(\d+)/i)?.[1]);
    expect(cookieMaxAge).toBeGreaterThan(0);
    expect(cookieMaxAge).toBeLessThanOrEqual(600);
  });

  it("sets Secure cookie names and attributes for secure production login", async () => {
    const routes = await loadRoutes({
      NODE_ENV: "production",
      MEDICHANNEL_BACKEND_URL: SECURE_BACKEND_URL,
      MEDICHANNEL_DEMO_HTTP: "false",
      AUTH_COOKIE_SECURE: "true",
      MEDICHANNEL_PUBLIC_ORIGIN: SECURE_PUBLIC_ORIGIN,
    });
    const token = tokenWithExpiry();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson({ token }))
      .mockResolvedValueOnce(responseWithJson(USER));
    vi.stubGlobal("fetch", fetchMock);
    const response = await routes.login.POST(new NextRequest(
      `${SECURE_PUBLIC_ORIGIN}/api/v1/auth/login`,
      {
        method: "POST",
        headers: {
          origin: SECURE_PUBLIC_ORIGIN,
          cookie: `${routes.bff.CSRF_COOKIE}=${CSRF_TOKEN}`,
          "x-csrf-token": CSRF_TOKEN,
          "content-type": "application/json",
        },
        body: JSON.stringify({ email: "test@example.invalid", password: "synthetic" }),
      },
    ));

    expect(response.status).toBe(200);
    const [sessionCookie] = responseCookies(response);
    expect(sessionCookie).toContain("__Host-medichannel_session=");
    expect(sessionCookie).toMatch(/;\s*Secure/i);
    expect(sessionCookie).toMatch(/;\s*HttpOnly/i);
    expect(sessionCookie).toMatch(/;\s*SameSite=Lax/i);
    expect(sessionCookie).toMatch(/;\s*Path=\//i);
    expect(sessionCookie).not.toMatch(/;\s*Domain=/i);
  });

  it("retrieves an authenticated session and clears it after an upstream 401", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(USER))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const missing = await routes.me.GET(request("/api/v1/auth/me", "GET"));
    const current = await routes.me.GET(request("/api/v1/auth/me", "GET", {
      session: SESSION_TOKEN,
    }));
    const expired = await routes.me.GET(request("/api/v1/auth/me", "GET", {
      session: SESSION_TOKEN,
    }));

    expect(missing.status).toBe(401);
    expect(current.status).toBe(200);
    expect(await current.json()).toEqual(USER);
    expect(expired.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/auth/me`);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("revokes the current session on logout and clears both cookies", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.logout.POST(validPost(
      "/api/v1/auth/logout",
      undefined,
      SESSION_TOKEN,
    ));

    expect(response.status).toBe(204);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/auth/logout`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
    const cookies = responseCookies(response);
    expect(cookies).toHaveLength(2);
    expect(cookies[0]).toContain("medichannel_session=");
    expect(cookies[1]).toContain("medichannel_csrf=");
    expect(cookies.every((cookie) => /;\s*Max-Age=0/i.test(cookie))).toBe(true);
  });
});
