import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  formatNotificationTypeLabel,
  mergeUniqueNotifications,
} from "@/lib/customer-notifications";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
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
  const [bff, listRoute, readRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/notifications/me/route"),
    import("@/app/api/v1/notifications/me/[notificationId]/read/route"),
  ]);
  return { bff, listRoute, readRoute };
}

function makeListGet(query = "", session?: string): NextRequest {
  const headers = new Headers();
  if (session !== undefined) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest(
    `http://localhost/api/v1/notifications/me${query ? `?${query}` : ""}`,
    { method: "GET", headers },
  );
}

function makeReadPost(
  notificationId: string,
  options: {
    origin?: string;
    csrfCookie?: string;
    csrfHeader?: string;
    session?: string;
  } = {},
): NextRequest {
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
  return new NextRequest(
    `http://localhost/api/v1/notifications/me/${notificationId}/read`,
    { method: "POST", headers },
  );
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

describe("customer-notifications helpers", () => {
  it("deduplicates repeated notifications by ID and formats event labels", () => {
    const merged = mergeUniqueNotifications(
      [
        {
          notificationId: 701,
          notificationType: "THREE_NUMBERS_AWAY",
          message: "3 numbers away",
          read: false,
          createdAt: "2026-12-12T18:10:00+05:30",
        },
      ],
      [
        {
          notificationId: 701,
          notificationType: "THREE_NUMBERS_AWAY",
          message: "3 numbers away",
          read: true,
          createdAt: "2026-12-12T18:10:00+05:30",
        },
        {
          notificationId: 702,
          notificationType: "APPOINTMENT_CALLED",
          message: "Now serving",
          read: false,
          createdAt: "2026-12-12T18:20:00+05:30",
        },
      ],
    );

    expect(merged).toHaveLength(2);
    expect(merged[0].notificationId).toBe(702);
    expect(merged[1].notificationId).toBe(701);
    expect(merged[1].read).toBe(true);
    expect(formatNotificationTypeLabel("THREE_NUMBERS_AWAY")).toBe("3 Numbers Away");
    expect(formatNotificationTypeLabel("CONSULTATION_STARTED")).toBe("Consultation Started");
  });
});

describe("CT-09 customer notifications BFF routes", () => {
  it("allowlists notifications/me and notifications/me/{id}/read and rejects others", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("notifications/me").toString())
      .toBe(`${LOCAL_BACKEND_URL}/notifications/me`);
    expect(bff.backendUrl("notifications/me/701/read").toString())
      .toBe(`${LOCAL_BACKEND_URL}/notifications/me/701/read`);
    expect(() => bff.backendUrl("notifications/99")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("notifications/me/0/read")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("notifications/me/701/delete")).toThrow(bff.BackendConfigurationError);
  });

  it("handles GET notifications auth, query validation, pagination, and cookie clearing", async () => {
    const { listRoute } = await loadModules();
    const pagePayload = {
      items: [
        {
          notificationId: 701,
          notificationType: "APPOINTMENT_CALLED",
          message: "It is now your turn.",
          read: false,
          createdAt: "2026-12-12T18:30:00+05:30",
        },
      ],
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
      hasNext: false,
      hasPrevious: false,
      unreadCount: 1,
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(pagePayload, 200))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const anon = await listRoute.GET(makeListGet());
    const badPage = await listRoute.GET(makeListGet("page=-1", SESSION_TOKEN));
    const badFilter = await listRoute.GET(makeListGet("unreadOnly=maybe", SESSION_TOKEN));
    expect(anon.status).toBe(401);
    expect(badPage.status).toBe(400);
    expect(badFilter.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const ok = await listRoute.GET(makeListGet("page=0&size=10&unreadOnly=true", SESSION_TOKEN));
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(pagePayload);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/notifications/me?page=0&size=10&unreadOnly=true`);

    const expired = await listRoute.GET(makeListGet("", SESSION_TOKEN));
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("enforces Origin/CSRF, session, and numeric ID on POST mark-read and maps 200/403/404/401", async () => {
    const { readRoute } = await loadModules();
    const updatedPayload = {
      notificationId: 701,
      notificationType: "APPOINTMENT_CALLED",
      message: "It is now your turn.",
      read: true,
      createdAt: "2026-12-12T18:30:00+05:30",
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(updatedPayload, 200))
      .mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await readRoute.POST(
      makeReadPost("701", {
        origin: "http://attacker.invalid",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ notificationId: "701" }) },
    );
    const noSession = await readRoute.POST(
      makeReadPost("701", {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
      }),
      { params: Promise.resolve({ notificationId: "701" }) },
    );
    const badId = await readRoute.POST(
      makeReadPost("abc", {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ notificationId: "abc" }) },
    );
    expect(badOrigin.status).toBe(403);
    expect(noSession.status).toBe(401);
    expect(badId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const validOpts = {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
    };

    const ok = await readRoute.POST(
      makeReadPost("701", validOpts),
      { params: Promise.resolve({ notificationId: "701" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(updatedPayload);

    const forbidden = await readRoute.POST(
      makeReadPost("702", validOpts),
      { params: Promise.resolve({ notificationId: "702" }) },
    );
    expect(forbidden.status).toBe(403);

    const notFound = await readRoute.POST(
      makeReadPost("999", validOpts),
      { params: Promise.resolve({ notificationId: "999" }) },
    );
    expect(notFound.status).toBe(404);

    const expired = await readRoute.POST(
      makeReadPost("701", validOpts),
      { params: Promise.resolve({ notificationId: "701" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });
});
