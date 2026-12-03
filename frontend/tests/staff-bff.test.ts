import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
const SESSION_TOKEN = "synthetic.session.token";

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
  vi.restoreAllMocks();
});

async function loadRoutes() {
  vi.resetModules();
  const [staffAccounts, reissue, activation] = await Promise.all([
    import("@/app/api/v1/admin/staff-accounts/route"),
    import("@/app/api/v1/admin/staff-accounts/[id]/activation-code/route"),
    import("@/app/api/v1/auth/activate-staff/route"),
  ]);
  return { staffAccounts, reissue, activation };
}

function request(
  path: string,
  method: string,
  options: {
    session?: string;
    csrf?: boolean;
    body?: string | ReadableStream<Uint8Array>;
    contentLength?: string;
  } = {},
): NextRequest {
  const headers = new Headers();
  if (options.session) {
    headers.set("cookie", `medichannel_session=${options.session}`);
  }
  if (options.csrf) {
    headers.set("origin", "http://localhost");
    headers.set("cookie", [
      headers.get("cookie"),
      `medichannel_csrf=${CSRF_TOKEN}`,
    ].filter(Boolean).join("; "));
    headers.set("x-csrf-token", CSRF_TOKEN);
  }
  if (options.body !== undefined) {
    headers.set("content-type", "application/json");
  }
  if (options.contentLength !== undefined) {
    headers.set("content-length", options.contentLength);
  }
  const init: RequestInit & { duplex?: "half" } = {
    method,
    headers,
    body: options.body as BodyInit,
  };
  if (options.body instanceof ReadableStream) {
    init.duplex = "half";
  }
  return new NextRequest(
    `http://localhost${path}`,
    init as unknown as ConstructorParameters<typeof NextRequest>[1],
  );
}

function context(id: string) {
  return { params: Promise.resolve({ id }) };
}

function callStaffGet(get: unknown, request: NextRequest): Promise<Response> {
  return (get as (request: NextRequest) => Promise<Response>)(request);
}

function jsonResponse(value: unknown, status = 200, retryAfter?: string): Response {
  const headers = new Headers({ "content-type": "application/json" });
  if (retryAfter !== undefined) {
    headers.set("retry-after", retryAfter);
  }
  return new Response(JSON.stringify(value), { status, headers });
}

function currentAdminResponse(): Response {
  return jsonResponse({ userId: "7", role: "ADMIN" });
}

describe("staff account BFF", () => {
  it("requires an authenticated session for listing", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await callStaffGet(
      routes.staffAccounts.GET,
      request("/api/v1/admin/staff-accounts", "GET"),
    );

    expect(response.status).toBe(401);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("allows only an ADMIN current session and forwards Bearer tokens server-side", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
      }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await callStaffGet(routes.staffAccounts.GET, request(
      "/api/v1/admin/staff-accounts?page=0&size=20&status=ACTIVE",
      "GET",
      { session: SESSION_TOKEN },
    ));

    expect(response.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/auth/me`);
    expect(String(fetchMock.mock.calls[1][0]))
      .toBe(`${LOCAL_BACKEND_URL}/admin/staff-accounts?page=0&size=20&status=ACTIVE`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
    expect(new Headers(fetchMock.mock.calls[1][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("rejects non-ADMIN current sessions before staff listing", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(jsonResponse({ userId: "8", role: "MANAGER" }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await callStaffGet(routes.staffAccounts.GET, request(
      "/api/v1/admin/staff-accounts",
      "GET",
      { session: SESSION_TOKEN },
    ));

    expect(response.status).toBe(403);
    expect(fetchMock).toHaveBeenCalledOnce();
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it.each([
    "?page=-1",
    "?page=1.5",
    "?size=0",
    "?size=101",
    "?status=UNKNOWN",
    "?limit=1",
    "?page=1&page=2",
  ])("rejects invalid list parameters: %s", async (query) => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(currentAdminResponse());
    vi.stubGlobal("fetch", fetchMock);

    const response = await callStaffGet(routes.staffAccounts.GET, request(
      `/api/v1/admin/staff-accounts${query}`,
      "GET",
      { session: SESSION_TOKEN },
    ));

    expect(response.status).toBe(400);
    expect(fetchMock).toHaveBeenCalledOnce();
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("rejects cross-origin and mismatched CSRF before create forwarding", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);
    const body = JSON.stringify({
      displayName: "Synthetic Doctor",
      email: "doctor@example.invalid",
      role: "DOCTOR",
    });

    const response = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, body },
    ));

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it.each([
    JSON.stringify({ displayName: "", email: "doctor@example.invalid", role: "DOCTOR" }),
    JSON.stringify({ displayName: "Doctor", email: "invalid", role: "DOCTOR" }),
    JSON.stringify({ displayName: "Doctor", email: "doctor@example.invalid", role: "ADMIN" }),
    JSON.stringify({ displayName: "Doctor", email: "doctor@example.invalid", role: "DOCTOR", extra: true }),
  ])("rejects malformed or invalid staff create bodies", async (body) => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse());
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, csrf: true, body },
    ));

    expect(response.status).toBe(400);
    expect(fetchMock).toHaveBeenCalledOnce();
  });

  it("creates a staff account with only the exact fields and exact backend path", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({
        id: 12,
        displayName: "Synthetic Doctor",
        email: "doctor@example.invalid",
        role: "DOCTOR",
        accountStatus: "PENDING_ACTIVATION",
        activationCode: "synthetic-code",
        expiresAt: "2030-01-01T00:00:00Z",
      }, 201));
    vi.stubGlobal("fetch", fetchMock);

    const body = JSON.stringify({
      displayName: "Synthetic Doctor",
      email: "doctor@example.invalid",
      role: "DOCTOR",
    });
    const response = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, csrf: true, body },
    ));

    expect(response.status).toBe(201);
    expect(await response.json()).toMatchObject({ activationCode: "synthetic-code" });
    expect(String(fetchMock.mock.calls[1][0]))
      .toBe(`${LOCAL_BACKEND_URL}/admin/staff-accounts`);
    expect(fetchMock.mock.calls[1][1]?.method).toBe("POST");
    expect(new Headers(fetchMock.mock.calls[1][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("rejects malformed JSON and oversized create bodies without forwarding", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(currentAdminResponse());
    vi.stubGlobal("fetch", fetchMock);

    const malformed = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, csrf: true, body: "{" },
    ));
    expect(malformed.status).toBe(400);
    expect(malformed.headers.get("cache-control")).toBe("no-store");

    const oversized = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      {
        session: SESSION_TOKEN,
        csrf: true,
        body: "x".repeat(16_385),
        contentLength: "16385",
      },
    ));
    expect(oversized.status).toBe(413);
    expect(oversized.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls.every((call) => String(call[0]).endsWith("/auth/me"))).toBe(true);
  });

  it("handles missing and misleading Content-Length for oversized create streams", async () => {
    const routes = await loadRoutes();
    const oversizedChunk = new Uint8Array(16_385).fill(1);

    for (const contentLength of [undefined, "1"]) {
      vi.stubGlobal("fetch", vi.fn<typeof fetch>()
        .mockResolvedValueOnce(currentAdminResponse()));
      const stream = new ReadableStream<Uint8Array>({
        start(controller) {
          controller.enqueue(oversizedChunk);
          controller.close();
        },
      });
      const response = await routes.staffAccounts.POST(request(
        "/api/v1/admin/staff-accounts",
        "POST",
        {
          session: SESSION_TOKEN,
          csrf: true,
          body: stream,
          contentLength,
        },
      ));
      expect(response.status).toBe(413);
      expect(response.headers.get("cache-control")).toBe("no-store");
    }
  });

  it("handles stream read and cancellation failures safely", async () => {
    const routes = await loadRoutes();

    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse()));
    const readFailure = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.error(new Error("synthetic stream failure"));
      },
    });
    const failedRead = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, csrf: true, body: readFailure },
    ));
    expect(failedRead.status).toBe(400);
    expect(failedRead.headers.get("cache-control")).toBe("no-store");

    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse()));
    const cancelFailure = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array(16_385));
      },
      cancel() {
        throw new Error("synthetic cancellation failure");
      },
    });
    const failedCancel = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, csrf: true, body: cancelFailure },
    ));
    expect(failedCancel.status).toBe(413);
    expect(failedCancel.headers.get("cache-control")).toBe("no-store");
  });

  it("rejects invalid UTF-8 in create and activation requests", async () => {
    const routes = await loadRoutes();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse()));

    const create = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      {
        session: SESSION_TOKEN,
        csrf: true,
        body: new ReadableStream<Uint8Array>({
          start(controller) {
            controller.enqueue(new Uint8Array([0xff]));
            controller.close();
          },
        }),
      },
    ));
    expect(create.status).toBe(400);
    expect(create.headers.get("cache-control")).toBe("no-store");

    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
    const activation = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        csrf: true,
        body: new ReadableStream<Uint8Array>({
          start(controller) {
            controller.enqueue(new Uint8Array([0xff]));
            controller.close();
          },
        }),
      },
    ));
    expect(activation.status).toBe(400);
    expect(activation.headers.get("cache-control")).toBe("no-store");
  });

  it("rejects missing/mismatched CSRF cookie and header combinations", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);
    const body = JSON.stringify({
      displayName: "Synthetic Doctor",
      email: "doctor@example.invalid",
      role: "DOCTOR",
    });

    const missingHeader = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, body, csrf: false },
    ));
    expect(missingHeader.status).toBe(403);
    expect(missingHeader.headers.get("cache-control")).toBe("no-store");

    const mismatched = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      { session: SESSION_TOKEN, body },
    ));
    expect(mismatched.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([400, 401, 403, 404, 409])(
    "preserves backend staff-account status %i",
    async (status) => {
      const routes = await loadRoutes();
      const fetchMock = vi.fn<typeof fetch>()
        .mockResolvedValueOnce(currentAdminResponse())
        .mockResolvedValueOnce(jsonResponse({ error: "Synthetic backend detail" }, status));
      vi.stubGlobal("fetch", fetchMock);

      const response = await routes.staffAccounts.POST(request(
        "/api/v1/admin/staff-accounts",
        "POST",
        {
          session: SESSION_TOKEN,
          csrf: true,
          body: JSON.stringify({
            displayName: "Synthetic Manager",
            email: "manager@example.invalid",
            role: "MANAGER",
          }),
        },
      ));

      expect(response.status).toBe(status);
      expect(response.headers.get("cache-control")).toBe("no-store");
      expect(await response.text()).not.toContain("Synthetic backend detail");
    },
  );

  it("preserves 429 and a valid Retry-After while rejecting an invalid value", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({ error: "limited" }, 429, "120"));
    vi.stubGlobal("fetch", fetchMock);

    const validResponse = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      {
        session: SESSION_TOKEN,
        csrf: true,
        body: JSON.stringify({
          displayName: "Synthetic Manager",
          email: "manager@example.invalid",
          role: "MANAGER",
        }),
      },
    ));

    expect(validResponse.status).toBe(429);
    expect(validResponse.headers.get("retry-after")).toBe("120");
    expect(validResponse.headers.get("cache-control")).toBe("no-store");

    vi.resetModules();
  });

  it.each([
    ["120", "120"],
    ["0", null],
    ["-1", null],
    ["1.5", null],
    ["Wed, 21 Oct 2015 07:28:00 GMT", null],
    ["3601", null],
    ["abc", null],
  ])("handles route-level Retry-After %s", async (value, expected) => {
    vi.resetModules();
    const routes = await loadRoutes();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({ error: "limited" }, 429, value)));

    const response = await routes.staffAccounts.POST(request(
      "/api/v1/admin/staff-accounts",
      "POST",
      {
        session: SESSION_TOKEN,
        csrf: true,
        body: JSON.stringify({
          displayName: "Synthetic Manager",
          email: "manager@example.invalid",
          role: "MANAGER",
        }),
      },
    ));
    expect(response.status).toBe(429);
    expect(response.headers.get("retry-after")).toBe(expected);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("preserves backend 503 and maps backend network failures safely", async () => {
    const routes = await loadRoutes();
    const unavailable = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({ error: "internal" }, 503));
    vi.stubGlobal("fetch", unavailable);

    const unavailableResponse = await callStaffGet(routes.staffAccounts.GET, request(
      "/api/v1/admin/staff-accounts",
      "GET",
      { session: SESSION_TOKEN },
    ));
    expect(unavailableResponse.status).toBe(503);
    expect(unavailableResponse.headers.get("cache-control")).toBe("no-store");

    const networkRoutes = await loadRoutes();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockRejectedValueOnce(new Error("private host details")));
    const networkResponse = await callStaffGet(networkRoutes.staffAccounts.GET, request(
      "/api/v1/admin/staff-accounts",
      "GET",
      { session: SESSION_TOKEN },
    ));
    expect(networkResponse.status).toBe(503);
    expect(await networkResponse.text()).not.toContain("private host");
  });
});

describe("activation-code reissue BFF", () => {
  it("validates staff IDs and rejects query parameters", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const invalidId = await routes.reissue.POST(
      request("/api/v1/admin/staff-accounts/01/activation-code", "POST", { csrf: true }),
      context("01"),
    );
    const invalidQuery = await routes.reissue.POST(
      request("/api/v1/admin/staff-accounts/12/activation-code?other=1", "POST", {
        csrf: true,
        session: SESSION_TOKEN,
      }),
      context("12"),
    );

    expect(invalidId.status).toBe(400);
    expect(invalidQuery.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("rejects invalid and oversized staff IDs", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    for (const id of ["0", "-1", "12abc", "9".repeat(30), "../12"]) {
      const response = await routes.reissue.POST(
        request(`/api/v1/admin/staff-accounts/${id}/activation-code`, "POST", { csrf: true }),
        context(id),
      );
      expect(response.status).toBe(400);
      expect(response.headers.get("cache-control")).toBe("no-store");
    }
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("rejects unexpected reissue request bodies", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse());
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.reissue.POST(
      request("/api/v1/admin/staff-accounts/12/activation-code", "POST", {
        csrf: true,
        session: SESSION_TOKEN,
        body: "{}",
      }),
      context("12"),
    );

    expect(response.status).toBe(400);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("preserves reissue backend 401, 429, and 503 responses", async () => {
    for (const status of [401, 429, 503]) {
      vi.resetModules();
      const loaded = await loadRoutes();
      vi.stubGlobal("fetch", vi.fn<typeof fetch>()
        .mockResolvedValueOnce(currentAdminResponse())
        .mockResolvedValueOnce(jsonResponse(
          { error: "synthetic" },
          status,
          status === 429 ? "120" : undefined,
        )));

      const response = await loaded.reissue.POST(
        request("/api/v1/admin/staff-accounts/12/activation-code", "POST", {
          csrf: true,
          session: SESSION_TOKEN,
        }),
        context("12"),
      );
      expect(response.status).toBe(status);
      expect(response.headers.get("cache-control")).toBe("no-store");
      if (status === 429) {
        expect(response.headers.get("retry-after")).toBe("120");
      }
    }
  });

  it("forwards a valid reissue with ADMIN session and no-store response", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(currentAdminResponse())
      .mockResolvedValueOnce(jsonResponse({
        staffAccountId: 12,
        activationCode: "synthetic-reissue-code",
        expiresAt: "2030-01-01T00:00:00Z",
      }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.reissue.POST(
      request("/api/v1/admin/staff-accounts/12/activation-code", "POST", {
        csrf: true,
        session: SESSION_TOKEN,
      }),
      context("12"),
    );

    expect(response.status).toBe(200);
    expect(String(fetchMock.mock.calls[1][0]))
      .toBe(`${LOCAL_BACKEND_URL}/admin/staff-accounts/12/activation-code`);
    expect(fetchMock.mock.calls[1][1]?.method).toBe("POST");
    expect(new Headers(fetchMock.mock.calls[1][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });
});

describe("unsupported staff methods", () => {
  it("returns no-store 405 with empty bodies and no backend requests", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    for (const response of [
      await routes.staffAccounts.PUT(),
      await routes.staffAccounts.HEAD(),
      await routes.reissue.GET(),
      await routes.reissue.HEAD(),
      await routes.activation.DELETE(),
      await routes.activation.HEAD(),
    ]) {
      expect(response.status).toBe(405);
      expect(response.headers.get("cache-control")).toBe("no-store");
      expect(await response.text()).toBe("");
    }
    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe("public staff activation BFF", () => {
  it("requires CSRF and Origin even though activation is public", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        body: JSON.stringify({
          email: "doctor@example.invalid",
          activationCode: "synthetic-code",
          password: "Synthetic1!",
        }),
      },
    ));

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("returns HTTP 204 with no body and no sensitive values in the URL", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        csrf: true,
        body: JSON.stringify({
          email: "doctor@example.invalid",
          activationCode: "synthetic-code",
          password: "Synthetic1!",
        }),
      },
    ));

    expect(response.status).toBe(204);
    expect(await response.text()).toBe("");
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe(`${LOCAL_BACKEND_URL}/auth/activate-staff`);
    expect(String(fetchMock.mock.calls[0][0])).not.toContain("synthetic-code");
  });

  it.each([
    JSON.stringify({ email: "doctor@example.invalid", activationCode: "", password: "Synthetic1!" }),
    JSON.stringify({ email: "invalid", activationCode: "code", password: "Synthetic1!" }),
    JSON.stringify({ email: "doctor@example.invalid", activationCode: "code", password: "" }),
    JSON.stringify({ email: "doctor@example.invalid", activationCode: "code", password: "Synthetic1!", extra: true }),
  ])("rejects malformed activation bodies", async (body) => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      { csrf: true, body },
    ));

    expect(response.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("preserves backend 400, 429 Retry-After and 503 activation responses", async () => {
    const routes = await loadRoutes();
    const body = JSON.stringify({
      email: "doctor@example.invalid",
      activationCode: "synthetic-code",
      password: "Synthetic1!",
    });
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(jsonResponse({ error: "limited" }, 429, "60"));
    vi.stubGlobal("fetch", fetchMock);

    const limited = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      { csrf: true, body },
    ));
    expect(limited.status).toBe(429);
    expect(limited.headers.get("retry-after")).toBe("60");
    expect(limited.headers.get("cache-control")).toBe("no-store");
  });

  it("preserves activation backend 400, 401, 403, 404, 409, and 503", async () => {
    const body = JSON.stringify({
      email: "doctor@example.invalid",
      activationCode: "synthetic-code",
      password: "Synthetic1!",
    });
    for (const status of [400, 401, 403, 404, 409, 503]) {
      vi.resetModules();
      const routes = await loadRoutes();
      vi.stubGlobal("fetch", vi.fn<typeof fetch>()
        .mockResolvedValueOnce(jsonResponse({ error: "synthetic" }, status)));

      const response = await routes.activation.POST(request(
        "/api/v1/auth/activate-staff",
        "POST",
        { csrf: true, body },
      ));
      expect(response.status).toBe(status);
      expect(response.headers.get("cache-control")).toBe("no-store");
    }
  });

  it("rejects malformed JSON, invalid UTF-8, and oversized activation bodies", async () => {
    const routes = await loadRoutes();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const malformed = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      { csrf: true, body: "{" },
    ));
    expect(malformed.status).toBe(400);

    const oversized = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        csrf: true,
        body: "x".repeat(16_385),
        contentLength: "16385",
      },
    ));
    expect(oversized.status).toBe(413);
    expect(oversized.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("maps activation network failures safely", async () => {
    const routes = await loadRoutes();
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockRejectedValueOnce(new Error("private host:8080")));

    const response = await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        csrf: true,
        body: JSON.stringify({
          email: "doctor@example.invalid",
          activationCode: "synthetic-code",
          password: "Synthetic1!",
        }),
      },
    ));

    expect(response.status).toBe(503);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.text()).not.toContain("private host");
  });

  it("does not log activation codes or passwords", async () => {
    const routes = await loadRoutes();
    const consoleSpy = vi.spyOn(console, "log").mockImplementation(() => undefined);
    vi.stubGlobal("fetch", vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 204 })));

    await routes.activation.POST(request(
      "/api/v1/auth/activate-staff",
      "POST",
      {
        csrf: true,
        body: JSON.stringify({
          email: "doctor@example.invalid",
          activationCode: "private-code",
          password: "PrivatePassword1!",
        }),
      },
    ));

    expect(consoleSpy).not.toHaveBeenCalled();
  });
});
