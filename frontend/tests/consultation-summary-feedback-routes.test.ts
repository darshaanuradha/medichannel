import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  extractFeedbackPayload,
  MAX_FEEDBACK_COMMENT_LENGTH,
  validateFeedbackInput,
} from "@/lib/consultation-summary";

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
  const [bff, summaryRoute, feedbackRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/appointments/me/[appointmentId]/consultation/summary/route"),
    import("@/app/api/v1/appointments/me/[appointmentId]/feedback/route"),
  ]);
  return { bff, summaryRoute, feedbackRoute };
}

function makeGet(path: string, session?: string): NextRequest {
  const headers = new Headers();
  if (session !== undefined) {
    headers.set("cookie", `medichannel_session=${session}`);
  }
  return new NextRequest(`http://localhost/api/v1/${path}`, {
    method: "GET",
    headers,
  });
}

function makeFeedbackPost(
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
    `http://localhost/api/v1/appointments/me/${appointmentId}/feedback`,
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

describe("consultation-summary feedback helpers", () => {
  it("validates rating 1-5 boundaries and optional 1000-char comment", () => {
    expect(validateFeedbackInput(1, "")).toEqual({});
    expect(validateFeedbackInput(5, "x".repeat(MAX_FEEDBACK_COMMENT_LENGTH))).toEqual({});
    expect(validateFeedbackInput(0, "ok").rating).toBe("Rating must be between 1 and 5");
    expect(validateFeedbackInput(6, "ok").rating).toBe("Rating must be between 1 and 5");
    expect(validateFeedbackInput(3.5, "ok").rating).toBe("Rating must be between 1 and 5");
    expect(validateFeedbackInput(4, "x".repeat(MAX_FEEDBACK_COMMENT_LENGTH + 1)).comment).toBe(
      "Comment must be at most 1000 characters",
    );

    expect(
      extractFeedbackPayload({
        rating: 5,
        comment: "  Very helpful  ",
        doctorId: 99,
        status: "approved",
      }),
    ).toEqual({
      payload: { rating: 5, comment: "Very helpful" },
      fieldErrors: {},
    });
    expect(extractFeedbackPayload({ rating: 4, comment: "   " })).toEqual({
      payload: { rating: 4 },
      fieldErrors: {},
    });
  });
});

describe("CT-08 consultation summary and feedback BFF routes", () => {
  it("allowlists summary and feedback paths and rejects unapproved paths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("appointments/me/501/consultation/summary").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/consultation/summary`);
    expect(bff.backendUrl("appointments/me/501/feedback").toString())
      .toBe(`${LOCAL_BACKEND_URL}/appointments/me/501/feedback`);
    expect(() => bff.backendUrl("appointments/99/consultation/summary")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/me/0/feedback")).toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("appointments/me/501/feedback/extra")).toThrow(bff.BackendConfigurationError);
  });

  it("handles GET consultation summary auth, validation, success, conflict, and cookie clearing", async () => {
    const { summaryRoute } = await loadModules();
    const summaryPayload = {
      appointmentId: 501,
      bookingReference: "MC-20261212-20-04-SYNTH",
      appointmentNumber: 4,
      patientFullName: "Synthetic Patient",
      doctorName: "Dr. Synthetic Specialist",
      doctorSlmcNumber: "SLMC-99881",
      specialisationName: "Cardiology",
      sessionDate: "2026-12-12",
      startTime: "18:00:00",
      endTime: "20:00:00",
      sessionType: "PHYSICAL",
      appointmentStatus: "COMPLETED",
      diagnosis: "Mild seasonal rhinitis",
      advice: "Stay hydrated",
      prescription: "Cetirizine 10mg nightly",
      hasFeedback: false,
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson(summaryPayload, 200))
      .mockResolvedValueOnce(
        responseWithJson(
          { error: "Consultation summary is available only after the appointment is completed" },
          409,
        ),
      )
      .mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const anon = await summaryRoute.GET(
      makeGet("appointments/me/501/consultation/summary"),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const badId = await summaryRoute.GET(
      makeGet("appointments/me/abc/consultation/summary", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "abc" }) },
    );
    expect(anon.status).toBe(401);
    expect(badId.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();

    const ok = await summaryRoute.GET(
      makeGet("appointments/me/501/consultation/summary", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(ok.status).toBe(200);
    expect(ok.headers.get("cache-control")).toBe("no-store");
    expect(await ok.json()).toEqual(summaryPayload);

    const beforeCompletion = await summaryRoute.GET(
      makeGet("502/consultation/summary", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "502" }) },
    );
    expect(beforeCompletion.status).toBe(409);

    const forbidden = await summaryRoute.GET(
      makeGet("appointments/me/503/consultation/summary", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "503" }) },
    );
    expect(forbidden.status).toBe(403);

    const expired = await summaryRoute.GET(
      makeGet("appointments/me/501/consultation/summary", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });

  it("enforces Origin/CSRF, session, and rating/comment bounds on POST feedback", async () => {
    const { feedbackRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 5 }, {
        origin: "http://attacker.invalid",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const noSession = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 5 }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const badRating = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 6, comment: "Good" }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    const longComment = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 5, comment: "c".repeat(1001) }, {
        origin: "http://localhost",
        csrfCookie: CSRF_TOKEN,
        csrfHeader: CSRF_TOKEN,
        session: SESSION_TOKEN,
      }),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );

    expect(badOrigin.status).toBe(403);
    expect(noSession.status).toBe(401);
    expect(badRating.status).toBe(400);
    expect(longComment.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards GET and POST feedback stripping extra fields and mapping 200, 201, 409, and 401", async () => {
    const { feedbackRoute } = await loadModules();
    const maxComment = "f".repeat(1000);
    const createdFeedback = {
      appointmentId: 501,
      doctorName: "Dr. Synthetic Specialist",
      submitted: true,
      feedbackId: 701,
      rating: 5,
      comment: maxComment,
      status: "PENDING",
      createdAt: "2026-12-12T19:30:00+05:30",
    };
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(
        responseWithJson(
          { appointmentId: 501, doctorName: "Dr. Synthetic Specialist", submitted: false },
          200,
        ),
      )
      .mockResolvedValueOnce(responseWithJson(createdFeedback, 201))
      .mockResolvedValueOnce(
        responseWithJson({ error: "Feedback has already been submitted for this appointment" }, 409),
      )
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    const getOk = await feedbackRoute.GET(
      makeGet("appointments/me/501/feedback", SESSION_TOKEN),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(getOk.status).toBe(200);
    expect(getOk.headers.get("cache-control")).toBe("no-store");
    expect(await getOk.json()).toEqual({
      appointmentId: 501,
      doctorName: "Dr. Synthetic Specialist",
      submitted: false,
    });

    const validOpts = {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
    };
    const created = await feedbackRoute.POST(
      makeFeedbackPost(
        "501",
        { rating: 5, comment: `  ${maxComment}  `, doctorId: 99, status: "approved" },
        validOpts,
      ),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(created.status).toBe(201);
    expect(created.headers.get("cache-control")).toBe("no-store");
    expect(await created.json()).toEqual(createdFeedback);
    expect(JSON.parse(String(fetchMock.mock.calls[1][1]?.body))).toEqual({
      rating: 5,
      comment: maxComment,
    });

    const duplicate = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 5 }, validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(duplicate.status).toBe(409);

    const expired = await feedbackRoute.POST(
      makeFeedbackPost("501", { rating: 5 }, validOpts),
      { params: Promise.resolve({ appointmentId: "501" }) },
    );
    expect(expired.status).toBe(401);
    expect(responseCookies(expired)[0]).toContain("medichannel_session=");
    expect(responseCookies(expired)[0]).toMatch(/;\s*Max-Age=0/i);
  });
});
