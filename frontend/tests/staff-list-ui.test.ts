import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api";
import {
    fetchStaffAccountPage,
    normalizeStaffPage,
    STAFF_PAGE_SIZE,
    staffAccountsEndpoint,
    staffListErrorMessage,
    staffListNavigationReducer,
    StaffAccountListView,
    type StaffStatusFilter,
} from "@/components/admin/StaffAccountList";
import type {
    StaffAccountPageResponse,
    StaffAccountSummary,
} from "@/lib/staff-contract";

const EMPTY_CALLBACK = () => undefined;

function renderList(
    overrides: Partial<Parameters<typeof StaffAccountListView>[0]> = {},
): string {
    const defaults: Parameters<typeof StaffAccountListView>[0] = {
        status: "ALL",
        onStatusChange: EMPTY_CALLBACK,
        loading: false,
        errorMessage: "",
        result: null,
        onRetry: EMPTY_CALLBACK,
        onPrevious: EMPTY_CALLBACK,
        onNext: EMPTY_CALLBACK,
    };
    return renderToStaticMarkup(
        createElement(StaffAccountListView, { ...defaults, ...overrides }),
    );
}

function account(id: number, role: "DOCTOR" | "MANAGER" = "DOCTOR"): StaffAccountSummary {
    return {
        id,
        displayName: `Synthetic Staff ${id}`,
        email: `staff${id}@example.invalid`,
        role,
        accountStatus: "ACTIVE",
        createdAt: "2030-01-01T00:00:00Z",
    };
}

function pageResponse(
    content: StaffAccountSummary[],
    page = 0,
    totalPages = 1,
): StaffAccountPageResponse {
    return {
        content,
        page,
        size: STAFF_PAGE_SIZE,
        totalElements: content.length,
        totalPages,
    };
}

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

describe("staff list query and pagination contract", () => {
    it("uses the default page size and omits status for All statuses", () => {
        expect(staffAccountsEndpoint(0, "ALL"))
            .toBe("/admin/staff-accounts?page=0&size=20");
    });

    it.each([
        ["PENDING_ACTIVATION", "PENDING_ACTIVATION"],
        ["ACTIVE", "ACTIVE"],
        ["DEACTIVATED", "DEACTIVATED"],
    ] as [StaffStatusFilter, string][])(
        "encodes the %s status filter for the BFF",
        (status, queryValue) => {
            expect(staffAccountsEndpoint(3, status))
                .toBe(`/admin/staff-accounts?page=3&size=20&status=${queryValue}`);
        },
    );

    it("normalizes invalid pages to zero and never exceeds the configured page size", () => {
        expect(normalizeStaffPage(-1)).toBe(0);
        expect(normalizeStaffPage(Number.NaN)).toBe(0);
        expect(staffAccountsEndpoint(Number.MAX_SAFE_INTEGER + 1, "ALL"))
            .toBe("/admin/staff-accounts?page=0&size=20");
        expect(STAFF_PAGE_SIZE).toBeLessThanOrEqual(100);
    });

    it("resets to page zero on status changes and bounds previous/next navigation", () => {
        const pageThree = { page: 3, status: "ALL" as const };
        expect(staffListNavigationReducer(pageThree, {
            type: "status",
            status: "ACTIVE",
        })).toEqual({ page: 0, status: "ACTIVE" });
        expect(staffListNavigationReducer(pageThree, { type: "previous" }))
            .toEqual({ page: 2, status: "ALL" });
        expect(staffListNavigationReducer(pageThree, {
            type: "next",
            totalPages: 5,
        })).toEqual({ page: 4, status: "ALL" });
        expect(staffListNavigationReducer(pageThree, {
            type: "next",
            totalPages: 4,
        })).toBe(pageThree);
        expect(staffListNavigationReducer(
            { page: 0, status: "ALL" },
            { type: "previous" },
        )).toEqual({ page: 0, status: "ALL" });
    });

    it("loads the server page with its actual metadata and preserves all returned records", async () => {
        const responseBody = pageResponse(
            [account(1), account(2, "MANAGER")],
            2,
            4,
        );
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
            new Response(JSON.stringify(responseBody), {
                status: 200,
                headers: { "content-type": "application/json" },
            }),
        );
        vi.stubGlobal("fetch", fetchMock);

        await expect(fetchStaffAccountPage(2, "ALL")).resolves.toEqual(responseBody);
        expect(fetchMock).toHaveBeenCalledWith(
            "/api/v1/admin/staff-accounts?page=2&size=20",
            expect.objectContaining({
                credentials: "same-origin",
                cache: "no-store",
            }),
        );

        const markup = renderList({ result: responseBody });
        expect(markup).toContain("Synthetic Staff 1");
        expect(markup).toContain("Synthetic Staff 2");
        expect(markup).toContain("Page 3 of 4");
        expect(markup).not.toContain("activationCode");
        expect(markup).not.toContain("passwordHash");
    });

    it("shows loading, empty and error states with a retry action", () => {
        expect(renderList({ loading: true })).toContain("Loading staff accounts...");

        const emptyMarkup = renderList({ result: pageResponse([]) });
        expect(emptyMarkup).toContain("No staff accounts found for this status.");

        const errorMarkup = renderList({
            errorMessage: "The staff account service is temporarily unavailable.",
        });
        expect(errorMarkup).toContain('role="alert"');
        expect(errorMarkup).toContain(">Retry</button>");
    });

    it("disables Previous on the first page and Next when the final page is shown", () => {
        const firstPageMarkup = renderList({
            result: pageResponse([account(1)], 0, 2),
        });
        expect(firstPageMarkup).toMatch(/<button[^>]*disabled=""[^>]*aria-label="Previous page of staff accounts"/);
        expect(firstPageMarkup).not.toMatch(/<button[^>]*disabled=""[^>]*aria-label="Next page of staff accounts"/);

        const lastPageMarkup = renderList({
            result: pageResponse([account(2)], 1, 2),
        });
        expect(lastPageMarkup).not.toMatch(/<button[^>]*disabled=""[^>]*aria-label="Previous page of staff accounts"/);
        expect(lastPageMarkup).toMatch(/<button[^>]*disabled=""[^>]*aria-label="Next page of staff accounts"/);
    });
});

describe("staff list safe errors", () => {
    it.each([
        [400, "request was invalid", false],
        [401, "session has expired", true],
        [403, "permission", false],
        [429, "120 seconds", false],
        [503, "temporarily unavailable", false],
    ])("maps HTTP %i to a safe UI outcome", (status, message, unauthorized) => {
        const result = staffListErrorMessage(
            new ApiError(status, "private backend details", status === 429 ? 120 : null),
        );
        expect(result.message.toLowerCase()).toContain(String(message).toLowerCase());
        expect(result.message).not.toContain("private backend details");
        expect(result.unauthorized).toBe(unauthorized);
    });

    it("handles invalid Retry-After and network failures without exposing details", () => {
        expect(staffListErrorMessage(new ApiError(429, "private", null)).message)
            .toContain("Please wait");
        expect(staffListErrorMessage(new TypeError("private host information")).message)
            .toContain("network error");
    });
});
