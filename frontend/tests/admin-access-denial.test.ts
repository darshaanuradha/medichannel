import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

/*
 * AD-05/AD-06: non-ADMIN users are refused on the ADMIN account proxy and on the
 * /admin page guard. The backend remains the authority; these tests prove the
 * frontend passes its refusal through without leaking detail.
 */

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const SESSION_TOKEN = "synthetic.session.token";
const CSRF_TOKEN = "A".repeat(43);
const UPSTREAM_DETAIL = "synthetic upstream denial detail";

beforeEach(() => {
  vi.stubEnv("NODE_ENV", "test");
  vi.stubEnv("MEDICHANNEL_BACKEND_URL", LOCAL_BACKEND_URL);
  vi.stubEnv("MEDICHANNEL_DEMO_HTTP", "false");
  vi.stubEnv("AUTH_COOKIE_SECURE", "false");
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.doUnmock("next/headers");
  vi.doUnmock("next/navigation");
  vi.doUnmock("next/server");
  vi.resetModules();
});

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

describe("ADMIN accounts proxy refuses non-ADMIN sessions", () => {
  async function loadRoute() {
    vi.resetModules();
    return import("@/app/api/v1/admin/accounts/[[...path]]/route");
  }

  function sessionRequest(url: string, method: string, body?: string): NextRequest {
    const headers = new Headers({
      cookie: `medichannel_session=${SESSION_TOKEN}; medichannel_csrf=${CSRF_TOKEN}`,
      origin: "http://localhost",
      "x-csrf-token": CSRF_TOKEN,
    });
    if (body !== undefined) headers.set("content-type", "application/json");
    return new NextRequest(`http://localhost${url}`, { method, headers, body });
  }

  const operations: Array<[string, string, string[] | undefined, string | undefined]> = [
    ["GET", "/api/v1/admin/accounts", undefined, undefined],
    ["POST", "/api/v1/admin/accounts", undefined,
      JSON.stringify({ email: "synthetic.staff@example.invalid", password: "Synthetic-Pass1!", role: "DOCTOR" })],
    ["POST", "/api/v1/admin/accounts/10/activate", ["10", "activate"], "{}"],
    ["POST", "/api/v1/admin/accounts/10/deactivate", ["10", "deactivate"], "{}"],
  ];

  it.each(operations)("%s %s returns a generic 403 when the backend refuses", async (method, url, path, body) => {
    const route = await loadRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ error: UPSTREAM_DETAIL }, 403)));
    const handler = method === "GET" ? route.GET : route.POST;

    const response = await handler(sessionRequest(url, method, body), { params: Promise.resolve({ path }) });

    expect(response.status).toBe(403);
    const text = await response.text();
    expect(JSON.parse(text)).toEqual({ error: "Access denied" });
    expect(text).not.toContain(UPSTREAM_DETAIL);
    expect(response.headers.get("set-cookie") ?? "").not.toMatch(/medichannel_session=;/);
  });
});

describe("ADMIN page guard", () => {
  async function loadGuard(options: { session: boolean; role?: string }) {
    vi.resetModules();
    vi.doMock("next/headers", () => ({
      cookies: async () => ({
        get: (name: string) => (options.session && name === "medichannel_session"
          ? { name, value: SESSION_TOKEN }
          : undefined),
      }),
    }));
    vi.doMock("next/navigation", () => ({
      redirect: (url: string) => {
        throw new Error(`REDIRECT:${url}`);
      },
    }));
    vi.doMock("next/server", async (importOriginal) => ({
      ...(await importOriginal<typeof import("next/server")>()),
      connection: async () => undefined,
    }));
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValue(jsonResponse({ userId: "7", role: options.role ?? "CUSTOMER" }));
    vi.stubGlobal("fetch", fetchMock);
    return { ...(await import("@/lib/server-auth")), fetchMock };
  }

  it("sends a visitor without a session to the login page", async () => {
    const { requireRole, fetchMock } = await loadGuard({ session: false });

    await expect(requireRole("ADMIN")).rejects.toThrow("REDIRECT:/login");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([
    ["CUSTOMER", "/patient/dashboard"],
    ["DOCTOR", "/doctor/dashboard"],
    ["MANAGER", "/staff/dashboard"],
  ])("sends a %s session away from /admin to %s", async (role, home) => {
    const { requireRole } = await loadGuard({ session: true, role });

    await expect(requireRole("ADMIN")).rejects.toThrow(`REDIRECT:${home}`);
  });

  it("lets an ADMIN session through", async () => {
    const { requireRole } = await loadGuard({ session: true, role: "ADMIN" });

    await expect(requireRole("ADMIN")).resolves.toEqual({ userId: "7", role: "ADMIN" });
  });
});
