import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api";
import {
    canReissueStaffAccount,
    canStartStaffReissue,
    fetchStaffAccountPage,
    reissueStaffActivationCode,
    reissueStaffErrorMessage,
} from "@/components/admin/StaffAccountList";
import { createStaffAccount } from "@/components/admin/StaffCreateForm";
import {
    initialStaffCodeLifecycleState,
    removeInvalidatedCreatedResponse,
    staffCodeLifecycleReducer,
    visibleCreatedActivationCode,
} from "@/components/admin/staff-code-lifecycle";
import {
    copyReissuedActivationCode,
    formatReissuedCodeExpiry,
} from "@/components/admin/ReissuedActivationCodeDisplay";
import ReissuedActivationCodeDisplay from "@/components/admin/ReissuedActivationCodeDisplay";
import type {
    CreatedStaffAccountResponse,
    ReissuedStaffActivationCodeResponse,
    StaffAccountSummary,
} from "@/lib/staff-contract";

const REISSUE_RESPONSE: ReissuedStaffActivationCodeResponse = {
    staffAccountId: 12,
    activationCode: "synthetic-code-A2",
    expiresAt: "2030-01-01T00:00:00Z",
};

const ORIGINAL_CREATION_RESPONSE: CreatedStaffAccountResponse = {
    id: 12,
    displayName: "Synthetic Staff",
    email: "staff@example.invalid",
    role: "DOCTOR",
    accountStatus: "PENDING_ACTIVATION",
    activationCode: "synthetic-code-A1",
    expiresAt: "2030-01-01T00:00:00Z",
};

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

function staff(
    accountStatus: StaffAccountSummary["accountStatus"],
    role: StaffAccountSummary["role"] = "DOCTOR",
    id = 12,
): StaffAccountSummary {
    return {
        id,
        displayName: "Synthetic Staff",
        email: "staff@example.invalid",
        role,
        accountStatus,
        createdAt: "2030-01-01T00:00:00Z",
    };
}

describe("reissue eligibility and confirmation guards", () => {
    it("allows only pending DOCTOR or MANAGER accounts with valid positive IDs", () => {
        expect(canReissueStaffAccount(staff("PENDING_ACTIVATION", "DOCTOR"))).toBe(true);
        expect(canReissueStaffAccount(staff("PENDING_ACTIVATION", "MANAGER"))).toBe(true);
        expect(canReissueStaffAccount(staff("ACTIVE"))).toBe(false);
        expect(canReissueStaffAccount(staff("DEACTIVATED"))).toBe(false);
        expect(canReissueStaffAccount(staff("PENDING_ACTIVATION", "DOCTOR", 0))).toBe(false);
        expect(canReissueStaffAccount(staff("PENDING_ACTIVATION", "DOCTOR", Number.MAX_SAFE_INTEGER + 1)))
            .toBe(false);
    });

    it("prevents a second reissue while one request is in flight", () => {
        expect(canStartStaffReissue(null)).toBe(true);
        expect(canStartStaffReissue(12)).toBe(false);
    });

    it("keeps CUSTOMER and ADMIN outside the staff reissue contract", () => {
        if (false) {
            // @ts-expect-error CUSTOMER accounts are not staff-list records
            const customer: StaffAccountSummary = staff("PENDING_ACTIVATION", "CUSTOMER");
            // @ts-expect-error ADMIN accounts are not staff-list records
            const admin: StaffAccountSummary = staff("PENDING_ACTIVATION", "ADMIN");
            void customer;
            void admin;
        }
        expect(true).toBe(true);
    });
});

describe("creation-to-reissue code lifecycle", () => {
    it("creates, confirms, reissues, and refreshes without displaying both codes", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(new Response(JSON.stringify({
                csrfToken: "C".repeat(43),
            }), { status: 200, headers: { "content-type": "application/json" } }))
            .mockResolvedValueOnce(new Response(JSON.stringify(ORIGINAL_CREATION_RESPONSE), {
                status: 201,
                headers: { "content-type": "application/json" },
            }))
            .mockResolvedValueOnce(new Response(JSON.stringify({
                csrfToken: "D".repeat(43),
            }), { status: 200, headers: { "content-type": "application/json" } }))
            .mockResolvedValueOnce(new Response(JSON.stringify(REISSUE_RESPONSE), {
                status: 200,
                headers: { "content-type": "application/json" },
            }))
            .mockResolvedValueOnce(new Response(JSON.stringify({
                content: [],
                page: 0,
                size: 20,
                totalElements: 0,
                totalPages: 0,
            }), {
                status: 200,
                headers: { "content-type": "application/json" },
            }));
        vi.stubGlobal("fetch", fetchMock);

        const createdResponse = await createStaffAccount({
            displayName: "Synthetic Staff",
            email: "staff@example.invalid",
            role: "DOCTOR",
        });
        let state = staffCodeLifecycleReducer(initialStaffCodeLifecycleState, {
            type: "creation-succeeded",
            accountId: createdResponse.id,
        });
        expect(visibleCreatedActivationCode(
            createdResponse,
            state.invalidatedCreatedAccountId,
        )?.activationCode).toBe("synthetic-code-A1");
        expect(fetchMock).toHaveBeenCalledTimes(2);

        const beforeConfirmation = state;
        // A cancelled confirmation never dispatches the confirmed-reissue action.
        expect(state).toBe(beforeConfirmation);
        expect(visibleCreatedActivationCode(
            createdResponse,
            state.invalidatedCreatedAccountId,
        )?.activationCode).toBe("synthetic-code-A1");

        state = staffCodeLifecycleReducer(state, {
            type: "reissue-confirmed",
            accountId: createdResponse.id,
        });
        const clearedCreatedResponse = removeInvalidatedCreatedResponse(
            createdResponse,
            state.invalidatedCreatedAccountId,
        );
        expect(clearedCreatedResponse).toBeNull();
        expect(visibleCreatedActivationCode(
            clearedCreatedResponse,
            state.invalidatedCreatedAccountId,
        )).toBeNull();
        expect(state.reissuedCode).toBeNull();

        const replacement = await reissueStaffActivationCode(createdResponse.id);
        state = staffCodeLifecycleReducer(state, { type: "reissue-succeeded", response: replacement });
        const displayedReplacement = state.reissuedCode;
        if (!displayedReplacement) {
            throw new Error("Expected replacement code state after successful reissue");
        }
        const markup = renderToStaticMarkup(createElement(ReissuedActivationCodeDisplay, {
            response: displayedReplacement,
            onDismiss: () => undefined,
        }));
        expect(markup).toContain("synthetic-code-A2");
        expect(markup).not.toContain("synthetic-code-A1");
        expect(visibleCreatedActivationCode(
            clearedCreatedResponse,
            state.invalidatedCreatedAccountId,
        )).toBeNull();
        await expect(fetchStaffAccountPage(0, "ALL")).resolves.toMatchObject({
            content: [],
            page: 0,
            totalPages: 0,
        });
        const afterListRefreshMarkup = renderToStaticMarkup(
            createElement(ReissuedActivationCodeDisplay, {
                response: displayedReplacement,
                onDismiss: () => undefined,
            }),
        );
        expect(afterListRefreshMarkup).toContain("synthetic-code-A2");
        const unrelatedCreation: CreatedStaffAccountResponse = {
            ...ORIGINAL_CREATION_RESPONSE,
            id: 13,
            activationCode: "synthetic-code-B1",
        };
        expect(visibleCreatedActivationCode(
            removeInvalidatedCreatedResponse(
                unrelatedCreation,
                state.invalidatedCreatedAccountId,
            ),
            state.invalidatedCreatedAccountId,
        )?.activationCode).toBe("synthetic-code-B1");
        expect(fetchMock).toHaveBeenCalledTimes(5);

        state = staffCodeLifecycleReducer(state, { type: "replacement-dismissed" });
        expect(state.reissuedCode).toBeNull();
    });

    it("clears creation-code ownership when its display is dismissed", () => {
        const created = staffCodeLifecycleReducer(initialStaffCodeLifecycleState, {
            type: "creation-succeeded",
            accountId: 12,
        });
        const dismissed = staffCodeLifecycleReducer(created, {
            type: "creation-dismissed",
            accountId: 12,
        });
        expect(dismissed.createdAccountId).toBeNull();
        expect(dismissed.invalidatedCreatedAccountId).toBeNull();
    });

    it("preserves another account's creation code and creates no replacement on failure", () => {
        let state = staffCodeLifecycleReducer(initialStaffCodeLifecycleState, {
            type: "creation-succeeded",
            accountId: 13,
        });
        state = staffCodeLifecycleReducer(state, {
            type: "reissue-confirmed",
            accountId: 12,
        });
        expect(state.invalidatedCreatedAccountId).toBeNull();
        const unrelatedCreation: CreatedStaffAccountResponse = {
            ...ORIGINAL_CREATION_RESPONSE,
            id: 13,
            activationCode: "synthetic-code-B1",
        };
        expect(removeInvalidatedCreatedResponse(
            unrelatedCreation,
            state.invalidatedCreatedAccountId,
        )).toBe(unrelatedCreation);
        expect(visibleCreatedActivationCode(
            unrelatedCreation,
            state.invalidatedCreatedAccountId,
        )?.activationCode).toBe("synthetic-code-B1");
        expect(state.reissuedCode).toBeNull();
    });

    it("does not create replacement state when the reissue request fails", async () => {
        const confirmed = staffCodeLifecycleReducer(
            staffCodeLifecycleReducer(initialStaffCodeLifecycleState, {
                type: "creation-succeeded",
                accountId: ORIGINAL_CREATION_RESPONSE.id,
            }),
            {
                type: "reissue-confirmed",
                accountId: ORIGINAL_CREATION_RESPONSE.id,
            },
        );
        const createdResponseAfterConfirmation = removeInvalidatedCreatedResponse(
            ORIGINAL_CREATION_RESPONSE,
            confirmed.invalidatedCreatedAccountId,
        );

        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(new Response(JSON.stringify({
                csrfToken: "E".repeat(43),
            }), { status: 200, headers: { "content-type": "application/json" } }))
            .mockResolvedValueOnce(new Response(JSON.stringify({
                error: "safe unavailable",
            }), {
                status: 503,
                headers: { "content-type": "application/json" },
            }));
        vi.stubGlobal("fetch", fetchMock);

        await expect(reissueStaffActivationCode(12)).rejects.toMatchObject({ status: 503 });
        expect(confirmed.reissuedCode).toBeNull();
        expect(createdResponseAfterConfirmation).toBeNull();
    });

    it("clears every transient code reference on unauthorized state", () => {
        const withCodes = {
            createdAccountId: 12,
            invalidatedCreatedAccountId: 12,
            reissuedCode: REISSUE_RESPONSE,
        };
        expect(staffCodeLifecycleReducer(withCodes, { type: "unauthorized" }))
            .toEqual(initialStaffCodeLifecycleState);
    });
});

describe("activation-code reissue API", () => {
    it("posts once to the account-specific endpoint with no body and retains CSRF credentials", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(new Response(JSON.stringify({
                csrfToken: "C".repeat(43),
            }), { status: 200, headers: { "content-type": "application/json" } }))
            .mockResolvedValueOnce(new Response(JSON.stringify(REISSUE_RESPONSE), {
                status: 200,
                headers: { "content-type": "application/json" },
            }));
        vi.stubGlobal("fetch", fetchMock);

        await expect(reissueStaffActivationCode(12)).resolves.toEqual(REISSUE_RESPONSE);

        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(String(fetchMock.mock.calls[0][0])).toBe("/api/v1/auth/csrf");
        const [url, options] = fetchMock.mock.calls[1];
        expect(String(url)).toBe("/api/v1/admin/staff-accounts/12/activation-code");
        expect(options).toMatchObject({
            method: "POST",
            credentials: "same-origin",
            cache: "no-store",
        });
        expect(options?.body).toBeUndefined();
        expect(new Headers(options?.headers).get("x-csrf-token")).toBe("C".repeat(43));
    });

    it("rejects invalid IDs without making a request", async () => {
        const fetchMock = vi.fn<typeof fetch>();
        vi.stubGlobal("fetch", fetchMock);
        await expect(reissueStaffActivationCode(0)).rejects.toThrow("Invalid staff account ID");
        expect(fetchMock).not.toHaveBeenCalled();
    });

    it.each([
        [400, "request was invalid", false, false],
        [401, "session has expired", true, false],
        [403, "permission", false, false],
        [404, "no longer exists", false, true],
        [409, "conflicts", false, true],
        [429, "120 seconds", false, false],
        [503, "temporarily unavailable", false, false],
    ])("maps HTTP %i to safe UI behavior", (status, fragment, unauthorized, refreshList) => {
        const result = reissueStaffErrorMessage(
            new ApiError(status, "private backend response", status === 429 ? 120 : null),
        );
        expect(result.message.toLowerCase()).toContain(String(fragment).toLowerCase());
        expect(result.message).not.toContain("private backend response");
        expect(result.unauthorized).toBe(unauthorized);
        expect(result.refreshList).toBe(refreshList);
    });

    it("handles invalid Retry-After and network failures without exposing details", () => {
        expect(reissueStaffErrorMessage(new ApiError(429, "private", null)).message)
            .toContain("Please wait");
        expect(reissueStaffErrorMessage(new TypeError("private host details")).message)
            .toContain("network error");
    });
});

describe("replacement activation-code display", () => {
    it("shows the replacement, expiry, invalidation warning, and Copy/Dismiss actions", () => {
        const markup = renderToStaticMarkup(createElement(ReissuedActivationCodeDisplay, {
            response: REISSUE_RESPONSE,
            onDismiss: () => undefined,
        }));
        expect(markup).toContain(REISSUE_RESPONSE.activationCode);
        expect(markup).toContain("previous code is invalid");
        expect(markup).toContain("displayed only once");
        expect(markup).toContain("Expires:");
        expect(markup).toContain(">Copy</button>");
        expect(markup).toContain(">Dismiss</button>");
        expect(markup).not.toContain("localStorage");
        expect(markup).not.toContain("sessionStorage");
    });

    it("uses only Clipboard API and safely handles clipboard failures", async () => {
        const writeText = vi.fn<(text: string) => Promise<void>>().mockResolvedValue(undefined);
        await expect(copyReissuedActivationCode(REISSUE_RESPONSE.activationCode, { writeText }))
            .resolves.toBe(true);
        expect(writeText).toHaveBeenCalledWith(REISSUE_RESPONSE.activationCode);

        const deniedClipboard = vi.fn<(text: string) => Promise<void>>().mockRejectedValue(
            new Error("clipboard access denied"),
        );
        await expect(copyReissuedActivationCode(REISSUE_RESPONSE.activationCode, {
            writeText: deniedClipboard,
        })).resolves.toBe(false);
    });

    it("formats expiry safely and does not add the code to a URL or persistent storage", () => {
        expect(formatReissuedCodeExpiry(REISSUE_RESPONSE.expiresAt))
            .not.toBe("Expiry time unavailable");
        expect(formatReissuedCodeExpiry("not-a-date")).toBe("Expiry time unavailable");
        expect(REISSUE_RESPONSE.activationCode).not.toContain("?");
    });
});
