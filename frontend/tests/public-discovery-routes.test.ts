import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  formatFeeLkr,
  formatSessionTime,
  sanitizeDoctorSearchQuery,
} from "@/lib/public-discovery";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";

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
  const [bff, doctorsRoute, specialisationsRoute, sessionDetailRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/public/doctors/route"),
    import("@/app/api/v1/public/specialisations/route"),
    import("@/app/api/v1/public/sessions/[sessionId]/route"),
  ]);
  return { bff, doctorsRoute, specialisationsRoute, sessionDetailRoute };
}

function responseWithJson(value: unknown, status = 200): Response {
  return new Response(JSON.stringify(value), {
    status,
    headers: { "content-type": "application/json" },
  });
}

describe("public discovery BFF routes", () => {
  it("allowlists only expected public discovery paths in server-bff", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("public/doctors").toString()).toBe(`${LOCAL_BACKEND_URL}/public/doctors`);
    expect(bff.backendUrl("public/specialisations").toString())
      .toBe(`${LOCAL_BACKEND_URL}/public/specialisations`);
    expect(bff.backendUrl("public/sessions/42").toString())
      .toBe(`${LOCAL_BACKEND_URL}/public/sessions/42`);

    expect(() => bff.backendUrl("public/sessions/0")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("public/sessions/abc")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("public/doctors/secret")).toThrow(bff.BackendConfigurationError);
  });

  it("forwards public doctor search filters without requiring authentication", async () => {
    const { doctorsRoute } = await loadModules();
    const payload = {
      items: [],
      page: 0,
      size: 6,
      totalItems: 0,
      totalPages: 0,
      hasNext: false,
      hasPrevious: false,
    };
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(responseWithJson(payload, 200));
    vi.stubGlobal("fetch", fetchMock);

    const req = new NextRequest(
      "http://localhost/api/v1/public/doctors?name=Perera&specialisation=1&date=2026-12-12&sessionType=online&sort=fee_asc&page=0&size=6&ignored=1",
    );
    const response = await doctorsRoute.GET(req);

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(payload);
    const calledUrl = new URL(String(fetchMock.mock.calls[0][0]));
    expect(calledUrl.pathname).toBe("/api/v1/public/doctors");
    expect(calledUrl.searchParams.get("name")).toBe("Perera");
    expect(calledUrl.searchParams.get("specialisation")).toBe("1");
    expect(calledUrl.searchParams.get("date")).toBe("2026-12-12");
    expect(calledUrl.searchParams.get("sessionType")).toBe("ONLINE");
    expect(calledUrl.searchParams.get("sort")).toBe("fee_asc");
    expect(calledUrl.searchParams.get("ignored")).toBeNull();
  });

  it("rejects invalid doctor search query parameters in the BFF before forwarding", async () => {
    const { doctorsRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badType = await doctorsRoute.GET(
      new NextRequest("http://localhost/api/v1/public/doctors?sessionType=HYBRID"),
    );
    const badDate = await doctorsRoute.GET(
      new NextRequest("http://localhost/api/v1/public/doctors?date=12-12-2026"),
    );
    const badSize = await doctorsRoute.GET(
      new NextRequest("http://localhost/api/v1/public/doctors?size=100"),
    );

    expect(badType.status).toBe(400);
    expect(badDate.status).toBe(400);
    expect(badSize.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("loads active specialisations anonymously with no-store header", async () => {
    const { specialisationsRoute } = await loadModules();
    const specs = [{ id: 1, name: "Cardiology", description: "Heart care" }];
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(responseWithJson(specs, 200));
    vi.stubGlobal("fetch", fetchMock);

    const response = await specialisationsRoute.GET();

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(specs);
  });

  it("validates sessionId and forwards public session detail or 404 safely", async () => {
    const { sessionDetailRoute } = await loadModules();
    const detail = {
      id: 15,
      doctorId: 1,
      doctorName: "Dr. Nimal Perera",
      sessionType: "ONLINE",
      numbersRemaining: 8,
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(detail, 200))
      .mockResolvedValueOnce(new Response(null, { status: 404 }));
    vi.stubGlobal("fetch", fetchMock);

    const invalidId = await sessionDetailRoute.GET(
      new NextRequest("http://localhost/api/v1/public/sessions/abc"),
      { params: Promise.resolve({ sessionId: "abc" }) },
    );
    expect(invalidId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const ok = await sessionDetailRoute.GET(
      new NextRequest("http://localhost/api/v1/public/sessions/15"),
      { params: Promise.resolve({ sessionId: "15" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(detail);

    const notFound = await sessionDetailRoute.GET(
      new NextRequest("http://localhost/api/v1/public/sessions/999"),
      { params: Promise.resolve({ sessionId: "999" }) },
    );
    expect(notFound.status).toBe(404);
  });
});

describe("public discovery helpers", () => {
  it("formats LKR fees, 12-hour times, and sanitizes valid filters", () => {
    expect(formatFeeLkr(4500)).toBe("LKR 4,500.00");
    expect(formatSessionTime("09:00:00")).toBe("9:00 AM");
    expect(formatSessionTime("18:30:00")).toBe("6:30 PM");

    const result = sanitizeDoctorSearchQuery(
      new URLSearchParams("name=%20Dr.%20Silva%20&sessionType=physical&sort=fee_desc"),
    );
    expect("params" in result && result.params.get("name")).toBe("Dr. Silva");
    expect("params" in result && result.params.get("sessionType")).toBe("PHYSICAL");
    expect("params" in result && result.params.get("sort")).toBe("fee_desc");
  });
});
