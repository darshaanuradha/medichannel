import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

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

async function loadRoute() {
  vi.resetModules();
  return import("@/app/api/v1/[...path]/route");
}

function createRequest(path: string, method: string, session?: string): NextRequest {
  const headers = new Headers();
  if (session) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest(`http://localhost${path}`, { method, headers });
}

function context(path: string[]) {
  return { params: Promise.resolve({ path }) };
}

describe("doctor BFF routes", () => {
  it("forwards the session list with a server-side Bearer header", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ content: [] }), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/doctor/sessions", "GET", SESSION_TOKEN),
      context(["doctor", "sessions"]),
    );

    expect(response.status).toBe(200);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/doctor/sessions`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
  });

  it("forwards appointments for one numeric session id", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ content: [] }), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    await route.GET(
      createRequest("/api/v1/doctor/sessions/7/appointments", "GET", SESSION_TOKEN),
      context(["doctor", "sessions", "7", "appointments"]),
    );

    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/doctor/sessions/7/appointments`);
  });

  it("rejects non-numeric session ids without calling the backend", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      createRequest("/api/v1/doctor/sessions/abc/appointments", "GET", SESSION_TOKEN),
      context(["doctor", "sessions", "abc", "appointments"]),
    );

    expect(response.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("rejects writes and unapproved query strings on doctor paths", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const deleteResponse = await route.DELETE(
      createRequest("/api/v1/doctor/sessions/7/appointments", "DELETE", SESSION_TOKEN),
      context(["doctor", "sessions", "7", "appointments"]),
    );
    const queryResponse = await route.GET(
      new NextRequest("http://localhost/api/v1/doctor/sessions?doctorId=5", {
        headers: { cookie: `medichannel_session=${SESSION_TOKEN}` },
      }),
      context(["doctor", "sessions"]),
    );
    const oversizedPageResponse = await route.GET(
      new NextRequest("http://localhost/api/v1/doctor/sessions?page=0&size=500", {
        headers: { cookie: `medichannel_session=${SESSION_TOKEN}` },
      }),
      context(["doctor", "sessions"]),
    );

    expect(deleteResponse.status).toBe(404);
    expect(queryResponse.status).toBe(404);
    expect(oversizedPageResponse.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards approved page and size parameters for the doctor session list", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ content: [], page: 1, size: 20, totalElements: 0, totalPages: 0 }), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await route.GET(
      new NextRequest("http://localhost/api/v1/doctor/sessions?page=1&size=20", {
        headers: { cookie: `medichannel_session=${SESSION_TOKEN}` },
      }),
      context(["doctor", "sessions"]),
    );

    expect(response.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledOnce();
    expect(String(fetchMock.mock.calls[0][0])).toContain("/doctor/sessions?page=1&size=20");
  });

  it("accepts only the named queue actions as POST", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const allowed = [
      ["/api/v1/doctor/sessions/7/start", ["doctor", "sessions", "7", "start"]],
      ["/api/v1/doctor/sessions/7/call-next", ["doctor", "sessions", "7", "call-next"]],
      ["/api/v1/doctor/sessions/7/end", ["doctor", "sessions", "7", "end"]],
      [
        "/api/v1/doctor/sessions/7/appointments/9/complete",
        ["doctor", "sessions", "7", "appointments", "9", "complete"],
      ],
    ] as const;
    for (const [url, path] of allowed) {
      const response = await route.POST(createRequest(url, "POST", SESSION_TOKEN), context([...path]));
      // Without a CSRF header the request is refused by the state-change check, not by the route.
      expect(response.status).not.toBe(404);
    }

    const unknownAction = await route.POST(
      createRequest("/api/v1/doctor/sessions/7/delete", "POST", SESSION_TOKEN),
      context(["doctor", "sessions", "7", "delete"]),
    );
    const unknownAppointmentAction = await route.POST(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/refund", "POST", SESSION_TOKEN),
      context(["doctor", "sessions", "7", "appointments", "9", "refund"]),
    );
    expect(unknownAction.status).toBe(404);
    expect(unknownAppointmentAction.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("allows only the consultation and message resources of one appointment", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({}), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);
    const base = ["doctor", "sessions", "7", "appointments", "9"];

    const getNotes = await route.GET(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/consultation", "GET", SESSION_TOKEN),
      context([...base, "consultation"]),
    );
    const putNotes = await route.PUT(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/consultation", "PUT", SESSION_TOKEN),
      context([...base, "consultation"]),
    );
    const postMessage = await route.POST(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/messages", "POST", SESSION_TOKEN),
      context([...base, "messages"]),
    );
    const putMessage = await route.PUT(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/messages", "PUT", SESSION_TOKEN),
      context([...base, "messages"]),
    );
    const deleteNotes = await route.DELETE(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/consultation", "DELETE", SESSION_TOKEN),
      context([...base, "consultation"]),
    );

    // The GET is forwarded to the backend; the writes stop at the CSRF check (no token sent here).
    expect(getNotes.status).toBe(200);
    expect(putNotes.status).not.toBe(404);
    expect(postMessage.status).not.toBe(404);
    expect(putMessage.status).toBe(404);
    expect(deleteNotes.status).toBe(404);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/doctor/sessions/7/appointments/9/consultation`);
  });

  it("allows GET on the consultation history only", async () => {
    const route = await loadRoute();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify([]), {
        status: 200,
        headers: { "content-type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);
    const base = ["doctor", "sessions", "7", "appointments", "9", "consultation"];

    const history = await route.GET(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/consultation/history", "GET", SESSION_TOKEN),
      context([...base, "history"]),
    );
    const deleteHistory = await route.DELETE(
      createRequest("/api/v1/doctor/sessions/7/appointments/9/consultation/history", "DELETE", SESSION_TOKEN),
      context([...base, "history"]),
    );

    expect(history.status).toBe(200);
    expect(deleteHistory.status).toBe(404);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/doctor/sessions/7/appointments/9/consultation/history`);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
