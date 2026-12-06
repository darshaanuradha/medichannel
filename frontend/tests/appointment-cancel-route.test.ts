import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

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
  const [bff, cancelRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/appointments/me/[appointmentId]/cancel/route"),
  ]);
  return { bff, cancelRoute };
}

function makePost(
  appointmentId: string,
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
  return new NextRequest(`http://localhost/api/v1/appointments/me/${appointmentId}/cancel`, {
    method: "POST",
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

describe("customer appointment cancellation BFF route", () => {
  it("allowlists appointments/me/{id}/cancel and rejects unapproved paths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("appointments/me/501/cancel").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/cancel`);
    expect(() => bff.backendUrl("appointments/me/0/cancel")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/99/cancel")).toThrow(bff.BackendConfigurationError);
  });

  it("enforces Origin/CSRF, session cookie, and numeric appointmentId before forwarding", async () => {
    const { cancelRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await cancelRoute.POST(
      makePost("501", {
        origin: "http://attacker.invalid",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const noSession = await cancelRoute.POST(
      makePost("501", {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const badId = await cancelRoute.POST(
      makePost("abc", {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "abc" }) },
    );

    expect(badOrigin.status).toBe(403);
    expect(noSession.status).toBe(401);
    expect(badId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards authenticated cancellation and maps 200, 401, 404, and 409 responses", async () => {
    const { cancelRoute } = await loadModules();
    const cancelledPayload = {
      appointmentId: 501,
      bookingReference: "MC-REF-501",
      sessionId: 20,
      appointmentNumber: 4,
      status: "CANCELLED",
      paymentStatus: "PENDING",
      cancelledAt: "2026-12-10T06:30:00+05:30",
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(cancelledPayload, 200))
      .mockResolvedValueOnce(responseWithJson({ error: "Paid appointments cannot be cancelled online" }, 409))
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const validOpts = {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
    };

    const ok = await cancelRoute.POST(
      makePost("501", validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(cancelledPayload);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/cancel`);

    const conflict = await cancelRoute.POST(
      makePost("502", validOpts),
      { params: Promise.resolve({ appointmentId: "502" }) },
    );
    expect(conflict.status).toBe(409);
    expect(await conflict.json()).toEqual({
      error: "Paid appointments cannot be cancelled online",
    });

    const notFound = await cancelRoute.POST(
      makePost("999", validOpts),
      { params: Promise.resolve({ appointmentId: "999" }) },
    );
    expect(notFound.status).toBe(404);

    const expired = await cancelRoute.POST(
      makePost("501", validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });
});
