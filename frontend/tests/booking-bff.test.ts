import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

const SESSION_TOKEN = "synthetic.session.token";
const CSRF_TOKEN = "A".repeat(43);
const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";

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

function request(
    path: string,
    method: string,
    options: {
        session?: boolean;
        csrf?: boolean;
        body?: string;
        contentType?: string;
    } = {},
): NextRequest {
    const headers = new Headers();
    if (options.session) {
        headers.set("cookie", "medichannel_session=" + SESSION_TOKEN);
    }
    if (options.csrf) {
        headers.set("origin", "http://localhost");
        headers.set("cookie", [
            headers.get("cookie"),
            `medichannel_csrf=${CSRF_TOKEN}`,
        ].filter(Boolean).join("; "));
        headers.set("x-csrf-token", CSRF_TOKEN);
    }
    if (options.contentType) {
        headers.set("content-type", options.contentType);
    }
    return new NextRequest(`http://localhost${path}`, {
        method,
        headers,
        body: options.body,
    });
}

function context(path: string[]) {
    return { params: Promise.resolve({ path }) };
}

function jsonResponse(value: unknown, status = 200): Response {
    return new Response(JSON.stringify(value), {
        status,
        headers: { "content-type": "application/json" },
    });
}

describe("booking BFF routes", () => {
    it("allows public session discovery with only approved query parameters", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
            jsonResponse({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
        );
        vi.stubGlobal("fetch", fetchMock);

        const response = await route.GET(
            request("/api/v1/sessions?date=2030-01-10&type=ONLINE&page=0&size=20", "GET"),
            context(["sessions"]),
        );

        expect(response.status).toBe(200);
        expect(String(fetchMock.mock.calls[0][0]))
            .toBe(`${LOCAL_BACKEND_URL}/sessions?date=2030-01-10&type=ONLINE&page=0&size=20`);
        expect(new Headers(fetchMock.mock.calls[0][1]?.headers).has("authorization")).toBe(false);
    });

    it("requires a session for customer history and doctor queue requests", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>();
        vi.stubGlobal("fetch", fetchMock);

        const history = await route.GET(
            request("/api/v1/appointments/me?page=0&size=20", "GET"),
            context(["appointments", "me"]),
        );
        const queue = await route.GET(
            request("/api/v1/doctor/sessions/12/appointments?page=0&size=20", "GET"),
            context(["doctor", "sessions", "12", "appointments"]),
        );

        expect(history.status).toBe(401);
        expect(queue.status).toBe(401);
        expect(fetchMock).not.toHaveBeenCalled();
    });

    it("forwards a booking with reason without accepting a client-supplied patient ID", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
            jsonResponse({ appointmentId: 7 }, 201),
        );
        vi.stubGlobal("fetch", fetchMock);

        const response = await route.POST(
            request("/api/v1/appointments", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ sessionId: 12, reason: "Chest checkup" }),
            }),
            context(["appointments"]),
        );

        expect(response.status).toBe(201);
        expect(fetchMock).toHaveBeenCalledOnce();
        expect(fetchMock.mock.calls[0][1]?.body)
            .toBe(JSON.stringify({ sessionId: 12, reason: "Chest checkup" }));

        const invalid = await route.POST(
            request("/api/v1/appointments", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ sessionId: 12, reason: "Chest checkup", patientId: 99 }),
            }),
            context(["appointments"]),
        );
        expect(invalid.status).toBe(400);
        expect(fetchMock).toHaveBeenCalledOnce();
    });

    it("forwards cancellation as a CSRF-protected bodyless POST", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }));
        vi.stubGlobal("fetch", fetchMock);

        const response = await route.POST(
            request("/api/v1/appointments/7/cancel", "POST", {
                session: true,
                csrf: true,
            }),
            context(["appointments", "7", "cancel"]),
        );

        expect(response.status).toBe(204);
        expect(response.headers.get("cache-control")).toBe("no-store");
        expect(fetchMock.mock.calls[0][1]).toMatchObject({
            method: "POST",
            body: undefined,
        });
        expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
            .toBe(`Bearer ${SESSION_TOKEN}`);
    });

    it("forwards approved doctor status updates through PATCH with CSRF", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }));
        vi.stubGlobal("fetch", fetchMock);

        const response = await route.PATCH(
            request("/api/v1/doctor/appointments/7/status", "PATCH", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ status: "IN_CONSULTATION" }),
            }),
            context(["doctor", "appointments", "7", "status"]),
        );

        expect(response.status).toBe(204);
        expect(fetchMock.mock.calls[0][1]).toMatchObject({
            method: "PATCH",
            body: JSON.stringify({ status: "IN_CONSULTATION" }),
        });
        expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
            .toBe(`Bearer ${SESSION_TOKEN}`);

        const invalid = await route.PATCH(
            request("/api/v1/doctor/appointments/7/status", "PATCH", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ status: "ARRIVED" }),
            }),
            context(["doctor", "appointments", "7", "status"]),
        );
        expect(invalid.status).toBe(400);
        expect(fetchMock).toHaveBeenCalledOnce();
    });

    it("maps the known missing-customer-profile conflict to a clear safe response", async () => {
        const route = await loadRoute();
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
            jsonResponse({ error: "Customer profile is not available" }, 409),
        ));

        const response = await route.GET(
            request("/api/v1/appointments/me", "GET", { session: true }),
            context(["appointments", "me"]),
        );
        const body = await response.json() as { error: string };

        expect(response.status).toBe(409);
        expect(body.error).toContain("no linked customer profile");
        expect(body.error).toContain("cannot create a patient profile");
        expect(body.error).not.toContain("Customer profile is not available");
    });

    it("rejects unapproved booking query parameters before forwarding", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>();
        vi.stubGlobal("fetch", fetchMock);

        const response = await route.GET(
            request("/api/v1/sessions?patientId=99", "GET"),
            context(["sessions"]),
        );

        expect(response.status).toBe(404);
        expect(fetchMock).not.toHaveBeenCalled();
    });

    it("forwards customer chat messages and feedback with strict validation", async () => {
        const route = await loadRoute();
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(jsonResponse({ id: 1 }, 201))
            .mockResolvedValueOnce(jsonResponse({ id: 2, rating: 5 }, 201));
        vi.stubGlobal("fetch", fetchMock);

        const chatResponse = await route.POST(
            request("/api/v1/appointments/7/messages", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ message: "Hello doctor" }),
            }),
            context(["appointments", "7", "messages"]),
        );
        expect(chatResponse.status).toBe(201);

        const feedbackResponse = await route.POST(
            request("/api/v1/appointments/7/feedback", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ rating: 5, comment: "Great consultation" }),
            }),
            context(["appointments", "7", "feedback"]),
        );
        expect(feedbackResponse.status).toBe(201);

        const invalidRating = await route.POST(
            request("/api/v1/appointments/7/feedback", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: JSON.stringify({ rating: 6 }),
            }),
            context(["appointments", "7", "feedback"]),
        );
        expect(invalidRating.status).toBe(400);
        expect(fetchMock).toHaveBeenCalledTimes(2);
    });

    it("forwards safe 409 messages for doctor/customer routes and uses generic 502 message", async () => {
        const route = await loadRoute();
        vi.stubGlobal("fetch", vi.fn<typeof fetch>()
            .mockResolvedValueOnce(jsonResponse({ error: "No arrived patient is waiting to be called" }, 409))
            .mockResolvedValueOnce(jsonResponse({ error: "Internal SQL error" }, 500)));

        const conflict = await route.POST(
            request("/api/v1/doctor/sessions/7/call-next", "POST", {
                session: true,
                csrf: true,
                contentType: "application/json",
                body: "{}",
            }),
            context(["doctor", "sessions", "7", "call-next"]),
        );
        expect(conflict.status).toBe(409);
        expect(await conflict.json()).toEqual({ error: "No arrived patient is waiting to be called" });

        const serverErr = await route.GET(
            request("/api/v1/appointments/me", "GET", { session: true }),
            context(["appointments", "me"]),
        );
        expect(serverErr.status).toBe(502);
        expect(await serverErr.json()).toEqual({ error: "Service is temporarily unavailable" });
    });
});
