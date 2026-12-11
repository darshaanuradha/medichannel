import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const SESSION_TOKEN = "synthetic.customer.jwt";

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

async function loadModules() {
  vi.resetModules();
  const [bff, dashboardRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/customers/me/dashboard/route"),
  ]);
  return { bff, dashboardRoute };
}

function makeGet(session?: string): NextRequest {
  const headers = new Headers();
  if (session !== undefined) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest("http://localhost/api/v1/customers/me/dashboard", {
    method: "GET",
    headers,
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

describe("CT-10 customer dashboard BFF route", () => {
  it("allowlists customers/me/dashboard and rejects cross-user paths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("customers/me/dashboard").toString())
      .toBe(`${LOCAL_BACKEND_URL}/customers/me/dashboard`);
    expect(() => bff.backendUrl("customers/99/dashboard")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("customers/me/dashboard/extra")).toThrow(bff.BackendConfigurationError);
  });

  it("denies anonymous requests and forwards authenticated empty and populated dashboard responses", async () => {
    const { dashboardRoute } = await loadModules();
    const emptyDashboard = {
      totalAppointments: 0,
      upcomingAppointments: 0,
      completedAppointments: 0,
      cancelledAppointments: 0,
      consultedDoctors: 0,
      unreadNotifications: 0,
      upcomingPreview: [],
      recentAppointments: [],
      recentNotifications: [],
    };
    const populatedDashboard = {
      totalAppointments: 6,
      upcomingAppointments: 1,
      completedAppointments: 3,
      cancelledAppointments: 1,
      consultedDoctors: 2,
      unreadNotifications: 2,
      upcomingPreview: [],
      recentAppointments: [],
      recentNotifications: [],
    };

    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(emptyDashboard, 200))
      .mockResolvedValueOnce(responseWithJson(populatedDashboard, 200))
      .mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(responseWithJson({ error: "Unable to load customer dashboard" }, 500))
      .mockRejectedValueOnce(new Error("connection refused"));
    vi.stubGlobal("fetch", fetchMock);

    const anon = await dashboardRoute.GET(makeGet());
    expect(anon.status).toBe(401);
    expect(anon.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();

    const emptyOk = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(emptyOk.status).toBe(200);
    expect(emptyOk.headers.get("cache-control")).toBe("no-store");
    expect(await emptyOk.json()).toEqual(emptyDashboard);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/customers/me/dashboard`);

    const populatedOk = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(populatedOk.status).toBe(200);
    expect(await populatedOk.json()).toEqual(populatedDashboard);

    const forbidden = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(forbidden.status).toBe(403);

    const expired = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);

    const upstreamError = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(upstreamError.status).toBe(502);
    expect(await upstreamError.json()).toEqual({ error: "Dashboard service is unavailable" });

    const unavailable = await dashboardRoute.GET(makeGet(SESSION_TOKEN));
    expect(unavailable.status).toBe(502);
  });
});
