import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import { sanitizeAppointmentHistoryQuery } from "@/lib/customer-appointments";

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
  const [bff, listRoute, detailRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/appointments/me/route"),
    import("@/app/api/v1/appointments/me/[appointmentId]/route"),
  ]);
  return { bff, listRoute, detailRoute };
}

function makeGet(url: string, session?: string): NextRequest {
  const headers = new Headers();
  if (session !== undefined) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest(url, { method: "GET", headers });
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

describe("customer appointment history BFF routes", () => {
  it("allowlists appointments/me and appointments/me/{id} only", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("appointments/me").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me`);
    expect(bff.backendUrl("appointments/me/501").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501`);
    expect(() => bff.backendUrl("appointments/me/0")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/me/abc")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/99")).toThrow(bff.BackendConfigurationError);
  });

  it("requires session cookie and validates query parameters on GET /api/v1/appointments/me", async () => {
    const { listRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const unauth = await listRoute.GET(makeGet("http://localhost/api/v1/appointments/me"));
    const badView = await listRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me?view=secret", SESSION_TOKEN),
    );
    const badSize = await listRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me?size=100", SESSION_TOKEN),
    );

    expect(unauth.status).toBe(401);
    expect(badView.status).toBe(400);
    expect(badSize.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards authenticated history query with Bearer token and clears cookie on upstream 401", async () => {
    const { listRoute } = await loadModules();
    const pagePayload = {
      items: [],
      view: "upcoming",
      page: 0,
      size: 10,
      totalItems: 0,
      totalPages: 0,
      hasNext: false,
      hasPrevious: false,
      totalAppointmentsCount: 0,
      upcomingCount: 0,
      completedCount: 0,
      distinctDoctorsCount: 0,
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(pagePayload, 200))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const ok = await listRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me?view=upcoming&page=0&size=10&extra=1", SESSION_TOKEN),
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(pagePayload);
    const calledUrl = new URL(String(fetchMock.mock.calls[0][0]));
    expect(calledUrl.pathname).toBe("/api/v1/appointments/me");
    expect(calledUrl.searchParams.get("view")).toBe("upcoming");
    expect(calledUrl.searchParams.get("extra")).toBeNull();
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);

    const expired = await listRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me", SESSION_TOKEN),
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("validates appointmentId and forwards detail or 404 safely", async () => {
    const { detailRoute } = await loadModules();
    const detailPayload = {
      appointmentId: 501,
      bookingReference: "MC-REF-501",
      nowServingNumber: 2,
      patientsAhead: 1,
      reason: "Synthetic own reason",
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(detailPayload, 200))
      .mockResolvedValueOnce(new Response(null, { status: 404 }));
    vi.stubGlobal("fetch", fetchMock);

    const invalidId = await detailRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me/abc", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "abc" }) },
    );
    expect(invalidId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const ok = await detailRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me/501", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(detailPayload);

    const missing = await detailRoute.GET(
      makeGet("http://localhost/api/v1/appointments/me/999", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "999" }) },
    );
    expect(missing.status).toBe(404);
  });

  it("sanitizes appointment history query parameters", () => {
    const valid = sanitizeAppointmentHistoryQuery(new URLSearchParams("view=PAST&page=1&size=20"));
    expect("params" in valid && valid.params.get("view")).toBe("past");
    expect("params" in valid && valid.params.get("page")).toBe("1");
    expect("params" in valid && valid.params.get("size")).toBe("20");
  });
});
