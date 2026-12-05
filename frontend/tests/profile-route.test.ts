import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import {
  extractProfilePayload,
  isCustomerProfile,
  sanitizeProfileFieldErrors,
  validateProfileFields,
} from "@/lib/profile-validation";
import type { CustomerProfile } from "@/lib/profile-validation";

const LOCAL_BACKEND_URL = "http://localhost:8080/api/v1";
const CSRF_TOKEN = "A".repeat(43);
const SESSION_TOKEN = "synthetic.customer.jwt";

const SAMPLE_PROFILE: CustomerProfile = {
  fullName: "Synthetic Patient",
  nic: "912345678V",
  dateOfBirth: "1991-05-14",
  gender: "FEMALE",
  phone: "0771234567",
  email: "synthetic.patient@example.invalid",
  address: "123 Synthetic Road, Colombo",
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
  const [bff, profileRoute] = await Promise.all([
    import("@/lib/server-bff"),
    import("@/app/api/v1/customers/me/profile/route"),
  ]);
  return { bff, profileRoute };
}

function makeRequest(
  method: "GET" | "PUT",
  options: {
    origin?: string;
    csrfCookie?: string;
    csrfHeader?: string;
    session?: string;
    body?: string;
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
  if (options.body !== undefined) {
    headers.set("content-type", "application/json");
  }
  return new NextRequest("http://localhost/api/v1/customers/me/profile", {
    method,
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

describe("customer profile BFF route", () => {
  it("allowlists only customers/me/profile and rejects cross-user customer paths", async () => {
    const { bff } = await loadModules();

    expect(bff.backendUrl("customers/me/profile").toString())
      .toBe(`${LOCAL_BACKEND_URL}/customers/me/profile`);
    expect(() => bff.backendUrl("customers/99/profile"))
      .toThrow(bff.BackendConfigurationError);
    expect(() => bff.backendUrl("customers/me/profile/extra"))
      .toThrow(bff.BackendConfigurationError);
  });

  it("rejects anonymous GET without calling backend", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const response = await profileRoute.GET(makeRequest("GET"));

    expect(response.status).toBe(401);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("forwards authenticated GET with Bearer token and returns no-store profile", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      responseWithJson({ ...SAMPLE_PROFILE, extraField: "ignored" }, 200),
    );
    vi.stubGlobal("fetch", fetchMock);

    const response = await profileRoute.GET(makeRequest("GET", { session: SESSION_TOKEN }));

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual(SAMPLE_PROFILE);
    expect(String(fetchMock.mock.calls[0][0])).toBe(`${LOCAL_BACKEND_URL}/customers/me/profile`);
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("authorization"))
      .toBe(`Bearer ${SESSION_TOKEN}`);
  });

  it("clears session cookie on upstream 401 and forwards 403/404 safely", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }));
    vi.stubGlobal("fetch", fetchMock);

    const unauthorized = await profileRoute.GET(makeRequest("GET", { session: SESSION_TOKEN }));
    const forbidden = await profileRoute.GET(makeRequest("GET", { session: SESSION_TOKEN }));
    const notFound = await profileRoute.GET(makeRequest("GET", { session: SESSION_TOKEN }));

    expect(unauthorized.status).toBe(401);
    expect(responseCookies(unauthorized)[0]).toContain("medichannel_session=");
    expect(responseCookies(unauthorized)[0]).toMatch(/;\s*Max-Age=0/i);
    expect(forbidden.status).toBe(403);
    expect(await forbidden.json()).toEqual({ error: "Access denied" });
    expect(notFound.status).toBe(404);
    expect(await notFound.json()).toEqual({ error: "Customer profile was not found" });
  });

  it("rejects PUT with invalid CSRF/origin or missing session before forwarding", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal("fetch", fetchMock);

    const badOrigin = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://attacker.invalid",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify(SAMPLE_PROFILE),
    }));
    const missingSession = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      body: JSON.stringify(SAMPLE_PROFILE),
    }));

    expect(badOrigin.status).toBe(403);
    expect(missingSession.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("validates profile fields in the BFF and strips spoofed IDs/roles on PUT", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      responseWithJson(SAMPLE_PROFILE, 200),
    );
    vi.stubGlobal("fetch", fetchMock);

    const invalid = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify({ ...SAMPLE_PROFILE, nic: "bad", phone: "0112345678" }),
    }));
    const invalidBody = await invalid.json() as { error: string; fieldErrors: Record<string, string> };
    expect(invalid.status).toBe(400);
    expect(invalidBody.fieldErrors.nic).toBeTruthy();
    expect(invalidBody.fieldErrors.phone).toBeTruthy();
    expect(fetchMock).not.toHaveBeenCalled();

    const valid = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify({
        ...SAMPLE_PROFILE,
        nic: "912345678v",
        gender: "female",
        userId: 999,
        customerId: 999,
        role: "ADMIN",
      }),
    }));

    expect(valid.status).toBe(200);
    expect(valid.headers.get("cache-control")).toBe("no-store");
    const forwardedBody = JSON.parse(String(fetchMock.mock.calls[0][1]?.body)) as Record<string, unknown>;
    expect(forwardedBody).toEqual(SAMPLE_PROFILE);
    expect(forwardedBody).not.toHaveProperty("userId");
    expect(forwardedBody).not.toHaveProperty("customerId");
    expect(forwardedBody).not.toHaveProperty("role");
  });

  it("forwards sanitized backend 400 fieldErrors and safe generic 409 conflict on PUT", async () => {
    const { profileRoute } = await loadModules();
    const fetchMock = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(responseWithJson({
        error: "Invalid profile request",
        fieldErrors: { email: "Email must be valid", secret: "strip-me" },
      }, 400))
      .mockResolvedValueOnce(responseWithJson({ error: "Profile could not be updated" }, 409));
    vi.stubGlobal("fetch", fetchMock);

    const badRequest = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify(SAMPLE_PROFILE),
    }));
    const conflict = await profileRoute.PUT(makeRequest("PUT", {
      origin: "http://localhost",
      csrfCookie: CSRF_TOKEN,
      csrfHeader: CSRF_TOKEN,
      session: SESSION_TOKEN,
      body: JSON.stringify(SAMPLE_PROFILE),
    }));

    expect(badRequest.status).toBe(400);
    expect(await badRequest.json()).toEqual({
      error: "Invalid profile request",
      fieldErrors: { email: "Email must be valid" },
    });
    expect(conflict.status).toBe(409);
    expect(await conflict.json()).toEqual({
      error: "Profile could not be updated",
    });
  });
});

describe("profile validation helpers", () => {
  it("validates profile fields and normalizes payloads safely", () => {
    expect(validateProfileFields(SAMPLE_PROFILE, "2026-12-05")).toEqual({});
    expect(isCustomerProfile(SAMPLE_PROFILE)).toBe(true);
    expect(isCustomerProfile({ fullName: "Only Name" })).toBe(false);
    expect(extractProfilePayload({
      ...SAMPLE_PROFILE,
      nic: "  912345678x ",
      gender: " other ",
      userId: "999",
    })).toEqual({
      ...SAMPLE_PROFILE,
      nic: "912345678X",
      gender: "OTHER",
    });
    expect(sanitizeProfileFieldErrors({
      nic: "Invalid NIC",
      password: "Not a profile field",
    })).toEqual({ nic: "Invalid NIC" });
  });
});
