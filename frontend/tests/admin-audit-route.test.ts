import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import { auditQuery } from "@/lib/admin-audit";
import { auditEventsEndpoint } from "@/app/(admin)/admin/reports/AuditLog";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const SESSION_TOKEN = "synthetic.session.token";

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

async function loadEventsRoute() {
  vi.resetModules();
  return import("@/app/api/v1/admin/audit-events/route");
}

async function loadOverviewRoute() {
  vi.resetModules();
  return import("@/app/api/v1/admin/system-overview/route");
}

function createRequest(url: string, session = true): NextRequest {
  const headers = new Headers();
  if (session) headers.set("cookie", `medichannel_session=${SESSION_TOKEN}`);
  return new NextRequest(`http://localhost${url}`, { method: "GET", headers });
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

const PAGE = {
  items: [{ id: "5", occurredAt: "2026-12-05T08:00:00Z", actorId: "1", action: "STAFF_PASSWORD_RESET", targetType: "USER", targetId: "10" }],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

describe("ADMIN audit-events BFF route", () => {
  it("requires a session", async () => {
    const route = await loadEventsRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(createRequest("/api/v1/admin/audit-events", false));

    expect(response.status).toBe(401);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards a rebuilt query with the Bearer token and no-store", async () => {
    const route = await loadEventsRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(jsonResponse(PAGE));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(createRequest(
      "/api/v1/admin/audit-events?page=02&size=50&action=ACCOUNT_DEACTIVATED&actorId=1&targetType=USER"
        + "&targetId=10&from=2026-12-01T00:00:00Z&to=2026-12-05T00:00:00%2B05:30",
    ));

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(PAGE);
    const [url, init] = fetchMock.mock.calls[0];
    const forwarded = new URL(String(url));
    expect(forwarded.origin + forwarded.pathname).toBe(`${LOCAL_BACKEND_URL}/admin/audit-events`);
    expect(Object.fromEntries(forwarded.searchParams)).toEqual({
      page: "2",
      size: "50",
      action: "ACCOUNT_DEACTIVATED",
      actorId: "1",
      targetType: "USER",
      targetId: "10",
      from: "2026-12-01T00:00:00Z",
      to: "2026-12-05T00:00:00+05:30",
    });
    expect(new Headers(init?.headers).get("authorization")).toBe(`Bearer ${SESSION_TOKEN}`);
    expect(init?.method).toBe("GET");
  });

  it.each([
    "?page=-1",
    "?size=0",
    "?size=101",
    "?action=NOTE_VIEWED",
    "?action=account_deactivated",
    "?targetType=UNKNOWN_ENTITY",
    "?actorId=0",
    "?targetId=abc",
    "?from=yesterday",
    "?from=2026-12-05",
    "?to=2026-12-05T00:00:00",
    "?from=2026-12-06T00:00:00Z&to=2026-12-05T00:00:00Z",
    "?page=1&page=2",
    "?email=someone@example.invalid",
    "?ip=127.0.0.1",
  ])("rejects %s without calling the backend", async (query) => {
    const route = await loadEventsRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(createRequest(`/api/v1/admin/audit-events${query}`));

    expect(response.status).toBe(400);
    expect(await response.json()).toEqual({ error: "Invalid audit request" });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([
    [400, 400, "Invalid audit request"],
    [403, 403, "Access denied"],
    [500, 502, "Audit service is unavailable"],
  ])("maps backend %i to a generic %i without backend detail", async (backend, expected, message) => {
    const route = await loadEventsRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
      jsonResponse({ error: "private backend detail: relation audit_logs" }, backend),
    ));

    const response = await route.GET(createRequest("/api/v1/admin/audit-events"));

    expect(response.status).toBe(expected);
    expect(await response.json()).toEqual({ error: message });
  });

  it("does not log a non-ADMIN out on 403 but clears the session on 401", async () => {
    const route = await loadEventsRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(jsonResponse({}, 403)));
    const denied = await route.GET(createRequest("/api/v1/admin/audit-events"));
    expect(denied.headers.get("set-cookie")).toBeNull();

    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(jsonResponse({}, 401)));
    const expired = await route.GET(createRequest("/api/v1/admin/audit-events"));
    expect(expired.status).toBe(401);
    expect(expired.headers.get("set-cookie")).toContain("medichannel_session=");
  });

  it("rejects a non-JSON backend response", async () => {
    const route = await loadEventsRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
      new Response("<html>", { status: 200, headers: { "content-type": "text/html" } }),
    ));

    expect((await route.GET(createRequest("/api/v1/admin/audit-events"))).status).toBe(502);
  });

  it("returns a fixed message when the backend is unreachable", async () => {
    const route = await loadEventsRoute();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockRejectedValue(new Error("connect ECONNREFUSED 10.0.0.5")));

    const response = await route.GET(createRequest("/api/v1/admin/audit-events"));

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ error: "Backend service is unavailable" });
  });

  it("exposes GET only", async () => {
    const route = await loadEventsRoute();
    expect(Object.keys(route).sort()).toEqual(["GET"]);
  });
});

describe("ADMIN system-overview BFF route", () => {
  it("forwards without a query and returns counts with no-store", async () => {
    const route = await loadOverviewRoute();
    const overview = { since: "2026-12-04T10:00:00Z", auditEvents: 4, accountsCreated: 1, accountsDeactivated: 1, passwordResets: 2 };
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(jsonResponse(overview));
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(createRequest("/api/v1/admin/system-overview"));

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(overview);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/admin/system-overview`);
  });

  it("rejects any query string and requires a session", async () => {
    const route = await loadOverviewRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    expect((await route.GET(createRequest("/api/v1/admin/system-overview?since=0"))).status).toBe(400);
    expect((await route.GET(createRequest("/api/v1/admin/system-overview", false))).status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("exposes GET only", async () => {
    const route = await loadOverviewRoute();
    expect(Object.keys(route).sort()).toEqual(["GET"]);
  });
});

describe("audit query helpers", () => {
  it("accepts an empty query", () => {
    expect(auditQuery(new URLSearchParams())?.toString()).toBe("");
  });

  it("builds the page query from local calendar days, with the end day included", () => {
    const endpoint = auditEventsEndpoint(
      { action: "STAFF_PASSWORD_RESET", actorId: " 1 ", targetId: "10", fromDate: "2026-12-01", toDate: "2026-12-01" },
      3,
    );
    expect(endpoint).not.toBeNull();
    const params = new URL(`http://x${endpoint}`).searchParams;
    expect(params.get("page")).toBe("3");
    expect(params.get("size")).toBe("20");
    expect(params.get("actorId")).toBe("1");
    expect(params.get("targetType")).toBe("USER");
    expect(Date.parse(params.get("to")!) - Date.parse(params.get("from")!)).toBeGreaterThanOrEqual(23 * 3600_000);
    // The page's query must pass the BFF's own validation.
    expect(auditQuery(params)).not.toBeNull();

    const sessionEndpoint = auditEventsEndpoint(
      { action: "SESSION_CANCELLED", actorId: "", targetType: "SESSION", targetId: "12", fromDate: "", toDate: "" },
      0,
    );
    expect(sessionEndpoint).not.toBeNull();
    const sessionParams = new URL(`http://x${sessionEndpoint}`).searchParams;
    expect(sessionParams.get("targetType")).toBe("SESSION");
    expect(sessionParams.get("targetId")).toBe("12");
    expect(auditQuery(sessionParams)).not.toBeNull();
  });

  it("refuses invalid ids and reversed dates before sending anything", () => {
    const base = { action: "", actorId: "", targetId: "", fromDate: "", toDate: "" };
    expect(auditEventsEndpoint({ ...base, actorId: "abc" }, 0)).toBeNull();
    expect(auditEventsEndpoint({ ...base, targetId: "0" }, 0)).toBeNull();
    expect(auditEventsEndpoint({ ...base, fromDate: "2026-12-05", toDate: "2026-12-01" }, 0)).toBeNull();
  });
});
