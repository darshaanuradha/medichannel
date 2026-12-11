import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const SESSION_TOKEN = "synthetic.session.token";
const CSRF_TOKEN = "A".repeat(43);
const EMAIL = "synthetic.doctor@example.invalid";
const PASSWORD = "Synthetic-Staff-Password1";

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

async function loadRoute() {
  vi.resetModules();
  return import("@/app/api/v1/admin/accounts/[[...path]]/route");
}

function createRequest(
  url: string,
  method: string,
  options: { session?: boolean; csrf?: boolean; body?: string; json?: boolean } = {},
): NextRequest {
  const headers = new Headers();
  const cookies: string[] = [];
  if (options.session) cookies.push(`medichannel_session=${SESSION_TOKEN}`);
  if (options.csrf) {
    cookies.push(`medichannel_csrf=${CSRF_TOKEN}`);
    headers.set("origin", "http://localhost");
    headers.set("x-csrf-token", CSRF_TOKEN);
  }
  if (cookies.length) headers.set("cookie", cookies.join("; "));
  if (options.json) headers.set("content-type", "application/json");
  return new NextRequest(`http://localhost${url}`, { method, headers, body: options.body });
}

function context(path?: string[]) {
  return { params: Promise.resolve({ path }) };
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

describe("ADMIN accounts BFF route", () => {
  it("requires a session before listing", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(createRequest("/api/v1/admin/accounts", "GET"), context());

    expect(response.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards a canonical list query with the session Bearer token", async () => {
    const route = await loadRoute();
    const page = { items: [{ userId: "10", role: "DOCTOR", active: true }], page: 1, size: 10, totalElements: 11, totalPages: 2 };
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(jsonResponse(page));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/admin/accounts?page=01&size=10&role=DOCTOR&active=true", "GET", { session: true }),
      context(),
    );

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual(page);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/admin/accounts?page=1&size=10&role=DOCTOR&active=true`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
  });

  it.each([
    "?size=0",
    "?size=101",
    "?page=-1",
    "?page=abc",
    "?role=doctor",
    "?role=GUEST",
    "?active=yes",
    "?email=someone@example.invalid",
    "?page=1&page=2",
  ])("rejects invalid list query %s without calling the backend", async (query) => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest(`/api/v1/admin/accounts${query}`, "GET", { session: true }),
      context(),
    );

    expect(response.status).toBe(400);
    expect(JSON.stringify(await response.json())).not.toContain("example.invalid");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([
    [["10"]],
    [["10", "delete"]],
    [["01", "activate"]],
    [["..", "activate"]],
    [["10", "activate", "extra"]],
  ])("rejects unknown sub-paths %s", async (path) => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const getResponse = await route.GET(
      createRequest("/api/v1/admin/accounts/x", "GET", { session: true }),
      context(path),
    );
    const postResponse = await route.POST(
      createRequest("/api/v1/admin/accounts/x", "POST", { session: true, csrf: true }),
      context(path),
    );

    expect(getResponse.status).toBe(404);
    expect(postResponse.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("requires CSRF validation for account creation", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/admin/accounts", "POST", {
        session: true,
        json: true,
        body: JSON.stringify({ email: EMAIL, password: PASSWORD, role: "DOCTOR" }),
      }),
      context(),
    );

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards account creation body unchanged and returns the safe summary", async () => {
    const route = await loadRoute();
    const body = JSON.stringify({ email: EMAIL, password: PASSWORD, role: "MANAGER" });
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ userId: "101", role: "MANAGER", active: true }, 201));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/admin/accounts", "POST", { session: true, csrf: true, json: true, body }),
      context(),
    );

    expect(response.status).toBe(201);
    const text = await response.text();
    expect(text).not.toContain(PASSWORD);
    expect(text).not.toContain(EMAIL);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/admin/accounts`);
    expect(fetchMock.mock.calls[0][1]?.body).toBe(body);
  });

  it("rejects non-JSON and oversized creation bodies", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const notJson = await route.POST(
      createRequest("/api/v1/admin/accounts", "POST", { session: true, csrf: true, body: "x" }),
      context(),
    );
    const tooLarge = await route.POST(
      createRequest("/api/v1/admin/accounts", "POST", {
        session: true, csrf: true, json: true, body: "x".repeat(5_000),
      }),
      context(),
    );

    expect(notJson.status).toBe(415);
    expect(tooLarge.status).toBe(413);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each(["activate", "deactivate"])("forwards %s with session and CSRF", async (action) => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ userId: "10", role: "DOCTOR", active: action === "activate" }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest(`/api/v1/admin/accounts/10/${action}`, "POST", { session: true, csrf: true }),
      context(["10", action]),
    );

    expect(response.status).toBe(200);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/admin/accounts/10/${action}`);
    expect(fetchMock.mock.calls[0][1]?.method).toBe("POST");
  });

  it("AD-03: forwards reset-password with CSRF and returns the one-time password uncached", async () => {
    const route = await loadRoute();
    const reset = { userId: "10", role: "DOCTOR", temporaryPassword: "Synthetic-Temp-1!", expiresAt: "2099-01-01T00:00:00Z" };
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(jsonResponse(reset));
    vi.stubGlobal("fetch", fetchMock);

    const withoutCsrf = await route.POST(
      createRequest("/api/v1/admin/accounts/10/reset-password", "POST", { session: true }),
      context(["10", "reset-password"]),
    );
    expect(withoutCsrf.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();

    const response = await route.POST(
      createRequest("/api/v1/admin/accounts/10/reset-password", "POST", { session: true, csrf: true }),
      context(["10", "reset-password"]),
    );
    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(reset);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/admin/accounts/10/reset-password`);
    expect(fetchMock.mock.calls[0][1]?.method).toBe("POST");
  });

  it("AD-03: reset-password is not reachable with GET", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/admin/accounts/10/reset-password", "GET", { session: true }),
      context(["10", "reset-password"]),
    );
    expect(response.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([
    [400, "Invalid account request"],
    [403, "Access denied"],
    [404, "Account not found"],
    [409, "The account change could not be completed"],
    [500, "Account service is unavailable"],
  ])("maps backend status %i to a generic message", async (status, message) => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ error: "private backend detail" }, status));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/admin/accounts/10/deactivate", "POST", { session: true, csrf: true }),
      context(["10", "deactivate"]),
    );

    const json = await response.json();
    expect(json).toEqual({ error: message });
    expect(JSON.stringify(json)).not.toContain("private backend detail");
  });

  it("clears the session cookie after an upstream 401", async () => {
    const route = await loadRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 401 })));

    const response = await route.GET(
      createRequest("/api/v1/admin/accounts", "GET", { session: true }),
      context(),
    );

    expect(response.status).toBe(401);
    expect(response.headers.get("set-cookie")).toMatch(/medichannel_session=;.*Max-Age=0/i);
  });
});

describe("server BFF allow-list for ADMIN accounts", () => {
  async function loadServerBff() {
    vi.resetModules();
    return import("@/lib/server-bff");
  }

  it("allows only the ADMIN account paths", async () => {
    const bff = await loadServerBff();
    expect(bff.backendUrl("admin/accounts").href).toBe(`${LOCAL_BACKEND_URL}/admin/accounts`);
    expect(bff.backendUrl("admin/accounts/7/deactivate").href)
      .toBe(`${LOCAL_BACKEND_URL}/admin/accounts/7/deactivate`);
    expect(bff.backendUrl("admin/accounts/7/unlock").href)
      .toBe(`${LOCAL_BACKEND_URL}/admin/accounts/7/unlock`);
    expect(bff.backendUrl("admin/accounts/7/reset-password").href)
      .toBe(`${LOCAL_BACKEND_URL}/admin/accounts/7/reset-password`);
    expect(bff.backendUrl("auth/first-login-password").href)
      .toBe(`${LOCAL_BACKEND_URL}/auth/first-login-password`);
    for (const path of [
      "admin/accounts/7", "admin/accounts/07/activate", "admin/users", "admin/accounts/7/delete",
      "admin/accounts/7/password", "auth/first-login-password/x",
    ]) {
      expect(() => bff.backendUrl(path)).toThrow(bff.BackendConfigurationError);
    }
  });

  it("refuses a query string on any path other than the account list", async () => {
    const bff = await loadServerBff();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    await expect(bff.requestBackend("crud-tests", {}, new URLSearchParams({ page: "1" })))
      .rejects.toBeInstanceOf(bff.BackendConfigurationError);
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
