import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

/* AD-03: first-login password change BFF route and login "change required" mapping. */

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
const EMAIL = "synthetic.doctor@example.invalid";
const TEMPORARY = "Synthetic-Temp-1!";
const NEW_PASSWORD = "Synthetic-New-Password2";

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

function createRequest(url: string, body: unknown, csrf = true): NextRequest {
  const headers = new Headers({ "content-type": "application/json" });
  if (csrf) {
    headers.set("cookie", `medichannel_csrf=${CSRF_TOKEN}`);
    headers.set("origin", "http://localhost");
    headers.set("x-csrf-token", CSRF_TOKEN);
  }
  return new NextRequest(`http://localhost${url}`, {
    method: "POST",
    headers,
    body: JSON.stringify(body),
  });
}

function jsonResponse(body: unknown, status: number) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

async function loadChangeRoute() {
  vi.resetModules();
  return import("@/app/api/v1/auth/first-login-password/route");
}

async function loadLoginRoute() {
  vi.resetModules();
  return import("@/app/api/v1/auth/login/route");
}

const body = { email: EMAIL, temporaryPassword: TEMPORARY, newPassword: NEW_PASSWORD };

describe("first-login password BFF route", () => {
  it("requires CSRF validation", async () => {
    const route = await loadChangeRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(createRequest("/api/v1/auth/first-login-password", body, false));

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards the change and returns 204 without setting a session", async () => {
    const route = await loadChangeRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(createRequest("/api/v1/auth/first-login-password", body));

    expect(response.status).toBe(204);
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/auth/first-login-password`);
    expect(JSON.parse(String(fetchMock.mock.calls[0][1]?.body))).toEqual(body);
  });

  it.each([
    [{}],
    [{ email: EMAIL, temporaryPassword: TEMPORARY }],
    [{ email: " ", temporaryPassword: TEMPORARY, newPassword: NEW_PASSWORD }],
    [{ email: EMAIL, temporaryPassword: TEMPORARY, newPassword: "x".repeat(129) }],
  ])("rejects invalid body %j without calling the backend", async (invalid) => {
    const route = await loadChangeRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(createRequest("/api/v1/auth/first-login-password", invalid));

    expect(response.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([
    [401, 401],
    [400, 400],
    [500, 502],
  ])("maps backend %i to %i with a generic message", async (backendStatus, expected) => {
    const route = await loadChangeRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ error: "private backend detail" }, backendStatus)));

    const response = await route.POST(createRequest("/api/v1/auth/first-login-password", body));
    const text = await response.text();

    expect(response.status).toBe(expected);
    expect(text).not.toContain("private backend detail");
    expect(text).not.toContain(EMAIL);
    expect(text).not.toContain(TEMPORARY);
    expect(text).not.toContain(NEW_PASSWORD);
  });
});

describe("login BFF route with a temporary password", () => {
  it("returns PASSWORD_CHANGE_REQUIRED and sets no session cookie", async () => {
    const route = await loadLoginRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      jsonResponse({ error: "Password change required", code: "PASSWORD_CHANGE_REQUIRED" }, 403),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/auth/login", { email: EMAIL, password: TEMPORARY }),
    );

    expect(response.status).toBe(403);
    expect((await response.json()).code).toBe("PASSWORD_CHANGE_REQUIRED");
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("treats any other backend 403 as a generic failure", async () => {
    const route = await loadLoginRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(jsonResponse({ error: "x" }, 403)));

    const response = await route.POST(
      createRequest("/api/v1/auth/login", { email: EMAIL, password: TEMPORARY }),
    );

    expect(response.status).toBe(502);
    expect(await response.text()).not.toContain("PASSWORD_CHANGE_REQUIRED");
  });
});
