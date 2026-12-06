import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  extractChatMessagePayload,
  MAX_CHAT_MESSAGE_LENGTH,
  validateChatMessage,
} from "@/lib/consultation-room";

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
  const [bff, roomRoute, messagesRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/appointments/me/[appointmentId]/consultation/route"),
    import("@/app/api/v1/appointments/me/[appointmentId]/consultation/messages/route"),
  ]);
  return { bff, roomRoute, messagesRoute };
}

function makeGet(appointmentId: string, session?: string): NextRequest {
  const headers = new Headers();
  if (session !== undefined) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest(
    `http://localhost/api/v1/appointments/me/${appointmentId}/consultation`,
    { method: "GET", headers },
  );
}

function makePost(
  appointmentId: string,
  body: unknown,
  options: {
    origin?: string;
    csrfCookie?: string;
    csrfHeader?: string;
    session?: string;
  } = {},
): NextRequest {
  const headers = new Headers({ "content-type": "application/json" });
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
    `http://localhost/api/v1/appointments/me/${appointmentId}/consultation/messages`,
    {
      method: "POST",
      headers,
      body: JSON.stringify(body),
    },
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

describe("consultation-room helpers", () => {
  it("validates 1 to 1000 character chat messages and extracts trimmed content only", () => {
    expect(validateChatMessage("Hello doctor")).toBeNull();
    expect(validateChatMessage("a".repeat(MAX_CHAT_MESSAGE_LENGTH))).toBeNull();
    expect(validateChatMessage("   ")).toBe("Message is required");
    expect(validateChatMessage("a".repeat(MAX_CHAT_MESSAGE_LENGTH + 1))).toBe(
      "Message must be at most 1000 characters",
    );

    expect(
      extractChatMessagePayload({
        content: "  Feeling better  ",
        senderUserId: 999,
        role: "DOCTOR",
      }),
    ).toEqual({ content: "Feeling better" });
    expect(extractChatMessagePayload({ content: 123 })).toBeNull();
    expect(extractChatMessagePayload(null)).toBeNull();
  });
});

describe("customer consultation BFF routes", () => {
  it("allowlists customer consultation paths and rejects unapproved paths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("appointments/me/501/consultation").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/consultation`);
    expect(bff.backendUrl("appointments/me/501/consultation/messages").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/consultation/messages`);
    expect(() => bff.backendUrl("appointments/me/0/consultation")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/99/consultation")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/me/501/consultation/extra")).toThrow(bff.BackendConfigurationError);
  });

  it("enforces session cookie and numeric appointmentId on GET and maps backend responses", async () => {
    const { roomRoute } = await loadModules();
    const roomPayload = {
      appointmentId: 501,
      bookingReference: "MC-20261212-20-01-SYNTH",
      doctorName: "Dr. Synthetic Specialist",
      specialisationName: "Cardiology",
      sessionDate: "2026-12-12",
      startTime: "18:00:00",
      endTime: "20:00:00",
      sessionType: "ONLINE",
      appointmentStatus: "IN_PROGRESS",
      roomStatus: "OPEN",
      canJoin: true,
      canSendMessages: true,
      startedAt: "2026-12-12T18:05:00+05:30",
      messages: [],
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(roomPayload, 200))
      .mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(responseWithJson({ error: "Online consultation is available only for online appointments" }, 409))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const anon = await roomRoute.GET(
      makeGet("501"),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const badId = await roomRoute.GET(
      makeGet("abc", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "abc" }) },
    );
    expect(anon.status).toBe(401);
    expect(badId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const ok = await roomRoute.GET(
      makeGet("501", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(roomPayload);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/consultation`);

    const forbidden = await roomRoute.GET(
      makeGet("501", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(forbidden.status).toBe(403);

    const notFound = await roomRoute.GET(
      makeGet("999", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "999" }) },
    );
    expect(notFound.status).toBe(404);

    const conflict = await roomRoute.GET(
      makeGet("502", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "502" }) },
    );
    expect(conflict.status).toBe(409);

    const expired = await roomRoute.GET(
      makeGet("501", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("enforces Origin/CSRF, session, and 1-1000 char validation on POST before forwarding", async () => {
    const { messagesRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await messagesRoute.POST(
      makePost("501", { content: "Hello" }, {
        origin: "http://attacker.invalid",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const noSession = await messagesRoute.POST(
      makePost("501", { content: "Hello" }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const blank = await messagesRoute.POST(
      makePost("501", { content: "   " }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const tooLong = await messagesRoute.POST(
      makePost("501", { content: "x".repeat(1001) }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );

    expect(badOrigin.status).toBe(403);
    expect(noSession.status).toBe(401);
    expect(blank.status).toBe(400);
    expect(tooLong.status).toBe(400);
    expect(await tooLong.json()).toEqual({
      error: "Message must be at most 1000 characters",
      fieldErrors: { content: "Message must be at most 1000 characters" },
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards exact 1000-char message stripping extra fields and handles 201, 409, and 401", async () => {
    const { messagesRoute } = await loadModules();
    const maxMessage = "m".repeat(1000);
    const createdMessage = {
      messageId: 901,
      appointmentId: 501,
      senderRole: "CUSTOMER",
      senderLabel: "You",
      fromCurrentUser: true,
      content: maxMessage,
      sentAt: "2026-12-12T18:15:00+05:30",
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(createdMessage, 201))
      .mockResolvedValueOnce(responseWithJson({ error: "This consultation has ended and is now read-only" }, 409))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const validOpts = {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
    };

    const created = await messagesRoute.POST(
      makePost("501", { content: `  ${maxMessage}  `, senderUserId: 999, role: "DOCTOR" }, validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(created.status).toBe(201);
    expect(created.headers.get("cache-control")).toBe("no-store");
    expect(await created.json()).toEqual(createdMessage);
    expect(JSON.parse(String(fetchMock.mock.calls[0][1]?.body))).toEqual({ content: maxMessage });

    const ended = await messagesRoute.POST(
      makePost("501", { content: "Any update?" }, validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(ended.status).toBe(409);
    expect(await ended.json()).toEqual({
      error: "This consultation has ended and is now read-only",
    });

    const expired = await messagesRoute.POST(
      makePost("501", { content: "Hello" }, validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });
});
