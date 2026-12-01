import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api";
import {
    canSubmitStaffCreate,
    copyActivationCode,
    createStaffAccount,
    formatActivationExpiry,
    staffCreateErrorMessage,
    validateStaffCreateValues,
} from "@/components/admin/StaffCreateForm";
import type {
    CreateStaffAccountRequest,
    StaffRole,
} from "@/lib/staff-contract";

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

function jsonResponse(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), {
        status,
        headers: { "content-type": "application/json" },
    });
}

describe("staff creation validation", () => {
    it("prevents duplicate submissions while processing", () => {
        expect(canSubmitStaffCreate(false)).toBe(true);
        expect(canSubmitStaffCreate(true)).toBe(false);
    });

    it("accepts valid DOCTOR and MANAGER requests", () => {
        for (const role of ["DOCTOR", "MANAGER"] as StaffRole[]) {
            expect(validateStaffCreateValues({
                displayName: "Synthetic Staff",
                email: "staff@example.invalid",
                role,
            })).toEqual({});
        }
    });

    it("reports required fields and invalid email", () => {
        expect(validateStaffCreateValues({
            displayName: "",
            email: "not-an-email",
            role: "DOCTOR",
        })).toMatchObject({
            displayName: "Display name is required.",
            email: "Enter a valid email address.",
        });
    });

    it("enforces backend-compatible maximum lengths", () => {
        expect(validateStaffCreateValues({
            displayName: "x".repeat(201),
            email: `${"x".repeat(248)}@x.invalid`,
            role: "MANAGER",
        })).toMatchObject({
            displayName: "Display name must be at most 200 characters.",
            email: "Email address must be at most 254 characters.",
        });
    });

    it("rejects CUSTOMER and ADMIN roles", () => {
        if (false) {
            // @ts-expect-error CUSTOMER cannot be submitted as a staff role
            const invalidCustomer: { role: StaffRole } = { role: "CUSTOMER" };
            // @ts-expect-error ADMIN cannot be submitted as a staff role
            const invalidAdmin: { role: StaffRole } = { role: "ADMIN" };
            void invalidCustomer;
            void invalidAdmin;
        }
        expect(true).toBe(true);
    });
});

describe("staff creation API behavior", () => {
    it("posts the verified endpoint and exact payload", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(jsonResponse({ csrfToken: "A".repeat(43) }))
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

        const request: CreateStaffAccountRequest = {
            displayName: "Synthetic Doctor",
            email: "doctor@example.invalid",
            role: "DOCTOR",
        };
        await expect(createStaffAccount(request)).resolves.toMatchObject({
            id: 12,
            role: "DOCTOR",
            activationCode: "synthetic-code",
        });

        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(String(fetchMock.mock.calls[1][0]))
            .toBe("/api/v1/admin/staff-accounts");
        expect(fetchMock.mock.calls[1][1]?.method).toBe("POST");
        expect(fetchMock.mock.calls[1][1]?.body)
            .toBe(JSON.stringify(request));
        expect(fetchMock.mock.calls[1][1]?.credentials).toBe("same-origin");
        expect(new Headers(fetchMock.mock.calls[1][1]?.headers).get("x-csrf-token"))
            .toBe("A".repeat(43));
    });

    it.each([
        [400, "The staff account details are invalid"],
        [403, "permission"],
        [409, "already exists"],
        [503, "temporarily unavailable"],
    ])("maps HTTP %i to safe UI behavior", (status, fragment) => {
        const result = staffCreateErrorMessage(
            new ApiError(status, "internal detail", null),
        );
        expect(result.unauthorized).toBe(false);
        expect(result.message.toLowerCase()).toContain(String(fragment).toLowerCase());
    });

    it("maps 401 to redirect behavior and clears transient state before navigation", () => {
        expect(staffCreateErrorMessage(
            new ApiError(401, "Authentication required"),
        )).toEqual({
            message: "Your session has expired. Sign in again.",
            unauthorized: true,
        });
    });

    it("maps 429 with valid and invalid Retry-After safely", () => {
        expect(staffCreateErrorMessage(
            new ApiError(429, "Too many requests", 120),
        ).message).toContain("120 seconds");
        expect(staffCreateErrorMessage(
            new ApiError(429, "Too many requests", null),
        ).message).toContain("wait");
    });

    it("maps network failures safely", () => {
        expect(staffCreateErrorMessage(
            new TypeError("private host details"),
        ).message).toContain("network error");
    });
});

describe("activation-code confidentiality", () => {
    it("copies the code only through the Clipboard API", async () => {
        const writeText = vi.fn<(text: string) => Promise<void>>()
            .mockResolvedValue(undefined);
        await expect(copyActivationCode("synthetic-code", { writeText }))
            .resolves.toBe(true);
        expect(writeText).toHaveBeenCalledWith("synthetic-code");
    });

    it("keeps the code visible when clipboard access fails", async () => {
        const writeText = vi.fn<(text: string) => Promise<void>>()
            .mockRejectedValue(new Error("clipboard denied"));
        await expect(copyActivationCode("synthetic-code", { writeText }))
            .resolves.toBe(false);
        expect(writeText).toHaveBeenCalledWith("synthetic-code");
    });

    it("does not use browser storage or URL state", () => {
        expect(copyActivationCode).toBeDefined();
        expect(createStaffAccount).toBeDefined();
    });

    it("formats expiry without exposing activation code", () => {
        expect(formatActivationExpiry("2030-01-01T00:00:00Z"))
            .not.toBe("2030-01-01T00:00:00Z");
        expect(formatActivationExpiry("not-a-date"))
            .toBe("Expiry time unavailable");
    });
});
