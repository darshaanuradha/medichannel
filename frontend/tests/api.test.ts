import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
    ApiError,
    apiDelete,
    apiGet,
    apiPost,
    apiPut,
} from "@/lib/api";
import type {
    CreateStaffAccountRequest,
    CreatedStaffAccountResponse,
    ReissuedStaffActivationCodeResponse,
    StaffAccountPageResponse,
} from "@/lib/staff-contract";

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

function jsonResponse(
    body: unknown,
    status = 200,
    headers: HeadersInit = { "content-type": "application/json" },
): Response {
    return new Response(JSON.stringify(body), { status, headers });
}

function csrfResponse(): Response {
    return jsonResponse({ csrfToken: "A".repeat(43) });
}

describe("structured API errors", () => {
    it.each([400, 401, 403, 404, 409, 503])(
        "preserves status %i and safe JSON error message",
        async (status) => {
            vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
                jsonResponse({ error: "Synthetic safe message" }, status),
            ));

            await expect(apiGet("/protected")).rejects.toMatchObject({
                name: "ApiError",
                status,
                message: "Synthetic safe message",
                retryAfter: null,
            });
        },
    );

    it("preserves valid Retry-After and 429 status", async () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
            jsonResponse(
                { error: "Too many requests" },
                429,
                {
                    "content-type": "application/json",
                    "retry-after": "120",
                },
            ),
        ));

        await expect(apiGet("/limited")).rejects.toMatchObject({
            status: 429,
            retryAfter: 120,
            message: "Too many requests",
        });
    });

    it.each([
        ["0", null],
        ["-1", null],
        ["1.5", null],
        ["Wed, 21 Oct 2015 07:28:00 GMT", null],
        ["3601", null],
        ["abc", null],
    ])("omits invalid Retry-After %s", async (value, expected) => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
            jsonResponse(
                { error: "Too many requests" },
                429,
                {
                    "content-type": "application/json",
                    "retry-after": value,
                },
            ),
        ));

        try {
            await apiGet("/limited");
            throw new Error("Expected ApiError");
        } catch (error) {
            expect(error).toBeInstanceOf(ApiError);
            expect((error as ApiError).status).toBe(429);
            expect((error as ApiError).retryAfter).toBe(expected);
        }
    });

    it("uses a generic message for non-JSON error responses", async () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
            new Response("internal details", {
                status: 502,
                headers: { "content-type": "text/plain" },
            }),
        ));

        await expect(apiGet("/staff")).rejects.toMatchObject({
            status: 502,
            message: "API Error: 502",
        });
    });

    it("returns undefined for HTTP 204 and empty success bodies", async () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>()
            .mockResolvedValueOnce(new Response(null, { status: 204 }))
            .mockResolvedValueOnce(new Response(null, {
                status: 200,
                headers: { "content-type": "application/json" },
            })));

        await expect(apiGet("/empty-204")).resolves.toBeUndefined();
        await expect(apiGet("/empty-200")).resolves.toBeUndefined();
    });

    it("does not wrap network failures as ApiError", async () => {
        const networkError = new TypeError("synthetic network failure");
        vi.stubGlobal("fetch", vi.fn<typeof fetch>()
            .mockRejectedValueOnce(networkError));

        await expect(apiGet("/network")).rejects.toBe(networkError);
    });
});

describe("API request behavior", () => {
    it("preserves JSON POST behavior and acquires CSRF", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(jsonResponse({ id: 12 }, 201));
        vi.stubGlobal("fetch", fetchMock);

        await expect(apiPost("/admin/staff-accounts", {
            displayName: "Synthetic Doctor",
            email: "doctor@example.invalid",
            role: "DOCTOR",
        })).resolves.toEqual({ id: 12 });

        expect(fetchMock).toHaveBeenCalledTimes(2);
        const [csrfUrl, csrfOptions] = fetchMock.mock.calls[0];
        expect(String(csrfUrl)).toBe("/api/v1/auth/csrf");
        expect(csrfOptions).toMatchObject({
            cache: "no-store",
            credentials: "same-origin",
        });

        const [endpointUrl, endpointOptions] = fetchMock.mock.calls[1];
        expect(String(endpointUrl)).toBe("/api/v1/admin/staff-accounts");
        expect(endpointOptions).toMatchObject({
            method: "POST",
            cache: "no-store",
            credentials: "same-origin",
            body: JSON.stringify({
                displayName: "Synthetic Doctor",
                email: "doctor@example.invalid",
                role: "DOCTOR",
            }),
        });
        expect(new Headers(endpointOptions?.headers).get("content-type"))
            .toBe("application/json");
        expect(new Headers(endpointOptions?.headers).get("x-csrf-token"))
            .toBe("A".repeat(43));
    });

    it("supports no-body POST without serializing undefined or setting JSON content type", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(new Response(null, { status: 204 }));
        vi.stubGlobal("fetch", fetchMock);

        await expect(apiPost(
            "/admin/staff-accounts/12/activation-code",
        )).resolves.toBeUndefined();

        expect(fetchMock).toHaveBeenCalledTimes(2);
        const [, endpointOptions] = fetchMock.mock.calls[1];
        expect(endpointOptions).toMatchObject({
            method: "POST",
            cache: "no-store",
            credentials: "same-origin",
        });
        expect(endpointOptions?.body).toBeUndefined();
        expect(new Headers(endpointOptions?.headers).has("content-type")).toBe(false);
        expect(new Headers(endpointOptions?.headers).get("x-csrf-token"))
            .toBe("A".repeat(43));
    });

    it("keeps GET, PUT, and DELETE consumers compatible", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(jsonResponse([{ id: 1 }]))
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(jsonResponse({ id: 2 }, 200))
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(new Response(null, { status: 204 }));
        vi.stubGlobal("fetch", fetchMock);

        await expect(apiGet<{ id: number }[]>("/crud-tests"))
            .resolves.toEqual([{ id: 1 }]);
        await expect(apiPut<{ id: number }>("/crud-tests/2", { name: "synthetic" }))
            .resolves.toEqual({ id: 2 });
        await expect(apiDelete("/crud-tests/2")).resolves.toBeUndefined();

        expect(fetchMock.mock.calls[1][0]).toBe("/api/v1/auth/csrf");
        expect(new Headers(fetchMock.mock.calls[0][1]?.headers).get("content-type"))
            .toBe("application/json");
        expect(fetchMock.mock.calls[3][0]).toBe("/api/v1/auth/csrf");
        expect(fetchMock.mock.calls[2][1]?.method).toBe("PUT");
        expect(fetchMock.mock.calls[2][1]?.body).toBe(JSON.stringify({ name: "synthetic" }));
        expect(fetchMock.mock.calls[4][1]?.method).toBe("DELETE");
        expect(fetchMock.mock.calls[4][1]?.credentials).toBe("same-origin");
    });
});

describe("staff TypeScript contracts", () => {
    it("accepts verified staff roles and response fields", () => {
        const request: CreateStaffAccountRequest = {
            displayName: "Synthetic Doctor",
            email: "doctor@example.invalid",
            role: "DOCTOR",
        };
        const created: CreatedStaffAccountResponse = {
            id: 12,
            displayName: "Synthetic Doctor",
            email: "doctor@example.invalid",
            role: "DOCTOR",
            accountStatus: "PENDING_ACTIVATION",
            activationCode: "synthetic-code",
            expiresAt: "2030-01-01T00:00:00Z",
        };
        const reissued: ReissuedStaffActivationCodeResponse = {
            staffAccountId: 12,
            activationCode: "synthetic-reissue-code",
            expiresAt: "2030-01-01T00:00:00Z",
        };
        const page: StaffAccountPageResponse = {
            content: [{
                id: 12,
                displayName: "Synthetic Doctor",
                email: "doctor@example.invalid",
                role: "DOCTOR",
                accountStatus: "PENDING_ACTIVATION",
                createdAt: "2030-01-01T00:00:00Z",
            }],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
        };

        expect(request.role).toBe("DOCTOR");
        expect(created.activationCode).toBe("synthetic-code");
        expect(reissued.staffAccountId).toBe(12);
        expect(page.content).toHaveLength(1);
    });

    it("does not allow CUSTOMER as a staff creation role", () => {
        if (false) {
            const invalid: CreateStaffAccountRequest = {
                displayName: "Synthetic Customer",
                email: "customer@example.invalid",
                // @ts-expect-error CUSTOMER is not a staff provisioning role
                role: "CUSTOMER",
            };
            void invalid;
        }
        expect(true).toBe(true);
    });
});
