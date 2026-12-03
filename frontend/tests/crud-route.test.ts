import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const SESSION_TOKEN = "synthetic.session.token";
const CSRF_TOKEN = "A".repeat(43);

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

async function loadCrudRoute() {
  vi.resetModules();
  return import("@/app/api/v1/[...path]/route");
}

function createRequest(
  path: string,
  method: string,
  options: { session?: string; csrf?: boolean; body?: string } = {},
): NextRequest {
  const headers = new Headers();
  if (options.session) {
    headers.set("cookie", `medichannel_session=${options.session}`);
  }
  if (options.csrf) {
    headers.set("origin", "http://localhost");
    headers.set("cookie", [
      headers.get("cookie"),
      `medichannel_csrf=${CSRF_TOKEN}`,
    ].filter(Boolean).join("; "));
    headers.set("x-csrf-token", CSRF_TOKEN);
    headers.set("content-type", "application/json");
  }
  return new NextRequest(`http://localhost${path}`, {
    method,
    headers,
    body: options.body,
  });
}

function context(path: string[]) {
  return { params: Promise.resolve({ path }) };
}

function responseCookies(response: Response): string[] {
  const headers = response.headers as Headers & { getSetCookie?: () => string[] };
  return headers.getSetCookie?.() ?? [response.headers.get("set-cookie") ?? ""];
}

describe("CRUD BFF route", () => {
  it("requires a session before forwarding", async () => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/crud-tests", "GET"),
      context(["crud-tests"]),
    );

    expect(response.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards allowlisted CRUD paths with a server-side Bearer header", async () => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify([{ id: 1 }]), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/crud-tests/12", "GET", { session: SESSION_TOKEN }),
      context(["crud-tests", "12"]),
    );

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual([{ id: 1 }]);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/crud-tests/12`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
  });

  it("requires CSRF validation for mutations", async () => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/crud-tests", "POST", {
        session: SESSION_TOKEN,
        body: JSON.stringify({ name: "synthetic" }),
      }),
      context(["crud-tests"]),
    );

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards valid mutations with both session and CSRF validation", async () => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ id: 2 }), {
        status: 201,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.POST(
      createRequest("/api/v1/crud-tests", "POST", {
        session: SESSION_TOKEN,
        csrf: true,
        body: JSON.stringify({ name: "synthetic" }),
      }),
      context(["crud-tests"]),
    );

    expect(response.status).toBe(201);
    expect(await response.json()).toEqual({ id: 2 });
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/crud-tests`);
    expect(fetchMock.mock.calls[0][1]?.method).toBe("POST");
    expect(fetchMock.mock.calls[0][1]?.body).toBe(JSON.stringify({ name: "synthetic" }));
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
  });

  it.each([
    [["auth", "me"]],
    [["crud-tests", "../auth"]],
    [["crud-tests", "01"]],
  ])("rejects paths outside the CRUD allowlist: %s", async (path) => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/unknown", "GET", { session: SESSION_TOKEN }),
      context(path),
    );

    expect(response.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("rejects query strings and clears the session after upstream 401", async () => {
    const route = await loadCrudRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const queryResponse = await route.GET(
      createRequest("/api/v1/crud-tests?limit=1", "GET", { session: SESSION_TOKEN }),
      context(["crud-tests"]),
    );
    const unauthorized = await route.GET(
      createRequest("/api/v1/crud-tests", "GET", { session: SESSION_TOKEN }),
      context(["crud-tests"]),
    );

    expect(queryResponse.status).toBe(404);
    expect(unauthorized.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledOnce();
    expect(responseCookies(unauthorized)[0]).toContain("medichannel_session=");
    expect(responseCookies(unauthorized)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("sets no-store on catch-all 401 and 204 responses", async () => {
    const route = await loadCrudRoute();
    const unauthorized = await route.GET(
      createRequest("/api/v1/crud-tests", "GET"),
      context(["crud-tests"]),
    );
    expect(unauthorized.status).toBe(401);
    expect(unauthorized.headers.get("cache-control")).toBe("no-store");

    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    const noContent = await route.DELETE(
      createRequest("/api/v1/crud-tests/12", "DELETE", { session: SESSION_TOKEN, csrf: true }),
      context(["crud-tests", "12"]),
    );
    expect(noContent.status).toBe(204);
    expect(noContent.headers.get("cache-control")).toBe("no-store");
  });

  it("returns no-store 415 for unsupported CRUD JSON content type", async () => {
    const route = await loadCrudRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
    const headers = new Headers({
      cookie: `medichannel_session=${SESSION_TOKEN}; medichannel_csrf=${CSRF_TOKEN}`,
      origin: "http://localhost",
      "x-csrf-token": CSRF_TOKEN,
      "content-type": "text/plain",
    });
    const response = await route.POST(
      new NextRequest("http://localhost/api/v1/crud-tests", {
        method: "POST",
        headers,
        body: "synthetic",
      }),
      context(["crud-tests"]),
    );
    expect(response.status).toBe(415);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("returns no-store 413 for oversized CRUD POST bodies", async () => {
    const route = await loadCrudRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
    const response = await route.POST(
      createRequest("/api/v1/crud-tests", "POST", {
        session: SESSION_TOKEN,
        csrf: true,
        body: "x".repeat(16_385),
      }),
      context(["crud-tests"]),
    );
    expect(response.status).toBe(413);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("returns no-store 503 for backend 503 and network failures", async () => {
    const route = await loadCrudRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 503 })));
    const backendUnavailable = await route.GET(
      createRequest("/api/v1/crud-tests", "GET", { session: SESSION_TOKEN }),
      context(["crud-tests"]),
    );
    expect(backendUnavailable.status).toBe(503);
    expect(backendUnavailable.headers.get("cache-control")).toBe("no-store");

    vi.resetModules();
    const networkRoute = await loadCrudRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockRejectedValueOnce(new Error("private host details")));
    const networkFailure = await networkRoute.GET(
      createRequest("/api/v1/crud-tests", "GET", { session: SESSION_TOKEN }),
      context(["crud-tests"]),
    );
    expect(networkFailure.status).toBe(503);
    expect(networkFailure.headers.get("cache-control")).toBe("no-store");
    expect(await networkFailure.text()).not.toContain("private host");
  });
});
