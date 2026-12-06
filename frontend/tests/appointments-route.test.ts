import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  extractBookingPayload,
  isBookingResponse,
  sanitizeBookingFieldErrors,
  validateBookingFields,
} from "@/lib/appointment-booking";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
const SESSION_TOKEN = "synthetic.customer.jwt";

const SAMPLE_CONFIRMATION = {
  appointmentId: 501,
  bookingReference: "MC-20261210-20-04-ABC123",
  sessionId: 20,
  doctorId: 10,
  doctorName: "Dr. Nimal Perera",
  specialisationName: "Cardiology",
  sessionDate: "2026-12-10",
  startTime: "10:00:00",
  endTime: "12:00:00",
  sessionType: "PHYSICAL",
  roomNumber: "C-204",
  roomLocation: "2nd Floor",
  appointmentNumber: 4,
  estimatedTime: "10:30:00",
  estimatedDateTime: "2026-12-10T10:30:00+05:30",
  fee: 4500,
  status: "BOOKED",
  paymentStatus: "PENDING",
  bookedAt: "2026-12-10T08:00:00+05:30",
};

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
  const [bff, appointmentsRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/appointments/route"),
  ]);
  return { bff, appointmentsRoute };
}

function makePost(options: {
  origin?: string;
  csrfCookie?: string;
  csrfHeader?: string;
  session?: string;
  body?: string;
} = {}): NextRequest {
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
  if (options.body !== undefined) {
    headers.set("content-type", "application/json");
  }
  return new NextRequest("http://localhost/api/v1/appointments", {
    method: "POST",
    headers,
    body: options.body,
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

describe("appointments BFF route", () => {
  it("allowlists appointments path in server-bff and rejects unapproved subpaths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("appointments").toString()).toBe(`${LOCAL_BACKEND_URL}/appointments`);
    expect(() => bff.backendUrl("appointments/99/override")).toThrow(bff.BackendConfigurationError);
  });

  it("rejects bad origin, invalid CSRF, or missing session before forwarding", async () => {
    const { appointmentsRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await appointmentsRoute.POST(makePost({
      origin: "http://attacker.invalid",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify({ sessionId: 20, reason: "Synthetic reason" }),
    }));
    const noSession = await appointmentsRoute.POST(makePost({
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      body: JSON.stringify({ sessionId: 20, reason: "Synthetic reason" }),
    }));

    expect(badOrigin.status).toBe(403);
    expect(noSession.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("validates payload, strips spoofed IDs/fields, and forwards authenticated booking", async () => {
    const { appointmentsRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      responseWithJson(SAMPLE_CONFIRMATION, 201),
    );
    vi.stubGlobal("fetch", fetchMock);

    const invalid = await appointmentsRoute.POST(makePost({
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify({ sessionId: 20, reason: "ab" }),
    }));
    expect(invalid.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const valid = await appointmentsRoute.POST(makePost({
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify({
        sessionId: 20,
        reason: "  Synthetic consultation reason  ",
        patientId: 999,
        userId: 999,
        appointmentNumber: 1,
        role: "ADMIN",
      }),
    }));

    expect(valid.status).toBe(201);
    expect(valid.headers.get("cache-control")).toBe("no-store");
    expect(await valid.json()).toEqual(SAMPLE_CONFIRMATION);
    const forwardedBody = JSON.parse(String(fetchMock.mock.calls[0][1]?.body)) as Record<string, unknown>;
    expect(forwardedBody).toEqual({
      sessionId: 20,
      reason: "Synthetic consultation reason",
    });
    expect(forwardedBody).not.toHaveProperty("patientId");
    expect(forwardedBody).not.toHaveProperty("userId");
    expect(forwardedBody).not.toHaveProperty("role");
  });

  it("clears session on upstream 401 and forwards 409 conflicts safely", async () => {
    const { appointmentsRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(responseWithJson({ error: "This session is full" }, 409));
    vi.stubGlobal("fetch", fetchMock);

    const validBody = JSON.stringify({ sessionId: 20, reason: "Synthetic reason" });
    const unauthorized = await appointmentsRoute.POST(makePost({
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: validBody,
    }));
    const conflict = await appointmentsRoute.POST(makePost({
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: validBody,
    }));

    expect(unauthorized.status).toBe(401);
    expect(responseCookies(unauthorized)[0]).toContain("medichannel_session=");
    expect(responseCookies(unauthorized)[0]).toMatch(/;\s*Max-Age=0/i);
    expect(conflict.status).toBe(409);
    expect(await conflict.json()).toEqual({ error: "This session is full" });
  });
});

describe("appointment booking validation helpers", () => {
  it("validates sessionId and reason bounds and sanitizes errors", () => {
    expect(validateBookingFields(20, "Synthetic chest checkup")).toEqual({});
    expect(validateBookingFields(null, "ab")).toEqual({
      sessionId: "Please select an available session",
      reason: "Reason for visit must be between 3 and 500 characters",
    });
    expect(extractBookingPayload({ sessionId: "20", reason: "  Follow-up  ", patientId: 1 }))
      .toEqual({ sessionId: 20, reason: "Follow-up" });
    expect(sanitizeBookingFieldErrors({ reason: "Required", secret: "drop" }))
      .toEqual({ reason: "Required" });
    expect(isBookingResponse(SAMPLE_CONFIRMATION)).toBe(true);
    expect(isBookingResponse({ appointmentId: 1 })).toBe(false);
  });
});
