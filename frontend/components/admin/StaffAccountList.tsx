"use client";

import { useEffect, useReducer, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { ApiError, apiGet, apiPost } from "@/lib/api";
import { isStaffAccountPageResponse } from "@/lib/staff-contract-validation";
import type {
    StaffAccountPageResponse,
    StaffAccountSummary,
    StaffAccountStatus,
    ReissuedStaffActivationCodeResponse,
} from "@/lib/staff-contract";

export const STAFF_PAGE_SIZE = 20;

export type StaffStatusFilter = StaffAccountStatus | "ALL";

const STAFF_STATUS_FILTERS: { value: StaffStatusFilter; label: string }[] = [
    { value: "ALL", label: "All statuses" },
    { value: "PENDING_ACTIVATION", label: "Pending activation" },
    { value: "ACTIVE", label: "Active" },
    { value: "DEACTIVATED", label: "Deactivated" },
];

export function normalizeStaffPage(page: number): number {
    return Number.isSafeInteger(page) && page >= 0 ? page : 0;
}

export interface StaffListNavigation {
    page: number;
    status: StaffStatusFilter;
}

export type StaffListNavigationAction =
    | { type: "status"; status: StaffStatusFilter }
    | { type: "previous" }
    | { type: "next"; totalPages: number };

export function staffListNavigationReducer(
    current: StaffListNavigation,
    action: StaffListNavigationAction,
): StaffListNavigation {
    switch (action.type) {
        case "status":
            return { page: 0, status: action.status };
        case "previous":
            return {
                ...current,
                page: normalizeStaffPage(current.page - 1),
            };
        case "next":
            return current.page + 1 < action.totalPages
                ? { ...current, page: current.page + 1 }
                : current;
    }
}

export function staffAccountsEndpoint(
    page: number,
    status: StaffStatusFilter,
): string {
    const query = new URLSearchParams({
        page: String(normalizeStaffPage(page)),
        size: String(STAFF_PAGE_SIZE),
    });
    if (status !== "ALL") {
        query.set("status", status);
    }
    return `/admin/staff-accounts?${query.toString()}`;
}

export function staffListErrorMessage(error: unknown): {
    message: string;
    unauthorized: boolean;
} {
    if (error instanceof ApiError) {
        switch (error.status) {
            case 400:
                return {
                    message: "The staff list request was invalid. Change the filter and try again.",
                    unauthorized: false,
                };
            case 401:
                return {
                    message: "Your session has expired. Sign in again.",
                    unauthorized: true,
                };
            case 403:
                return {
                    message: "You do not have permission to view staff accounts.",
                    unauthorized: false,
                };
            case 429:
                return {
                    message: error.retryAfter
                        ? `Too many requests. Try again in ${error.retryAfter} seconds.`
                        : "Too many requests. Please wait before trying again.",
                    unauthorized: false,
                };
            case 503:
                return {
                    message: "The staff account service is temporarily unavailable. Please try again.",
                    unauthorized: false,
                };
            default:
                return {
                    message: "Staff accounts could not be loaded. Please try again.",
                    unauthorized: false,
                };
        }
    }

    return {
        message: "A network error occurred. Check the connection and try again.",
        unauthorized: false,
    };
}

export async function fetchStaffAccountPage(
    page: number,
    status: StaffStatusFilter,
): Promise<StaffAccountPageResponse> {
    const requestedPage = normalizeStaffPage(page);
    let response: unknown;
    try {
        response = await apiGet<unknown>(staffAccountsEndpoint(requestedPage, status));
    } catch (error) {
        if (error instanceof ApiError && error.status >= 200 && error.status < 300) {
            throw new ApiError(502, "Invalid staff account list response");
        }
        throw error;
    }

    if (!isStaffAccountPageResponse(response, requestedPage, STAFF_PAGE_SIZE)) {
        throw new ApiError(502, "Invalid staff account list response");
    }
    return response;
}

export function canReissueStaffAccount(
    account: Pick<StaffAccountSummary, "id" | "accountStatus" | "role">,
): boolean {
    return (account.role === "DOCTOR" || account.role === "MANAGER")
        && account.accountStatus === "PENDING_ACTIVATION"
        && Number.isSafeInteger(account.id)
        && account.id > 0;
}

export function canStartStaffReissue(inFlightAccountId: number | null): boolean {
    return inFlightAccountId === null;
}

export function reissueStaffErrorMessage(error: unknown): {
    message: string;
    unauthorized: boolean;
    refreshList: boolean;
} {
    if (error instanceof ApiError) {
        switch (error.status) {
            case 400:
                return {
                    message: "The activation-code request was invalid. Refresh the list and try again.",
                    unauthorized: false,
                    refreshList: false,
                };
            case 401:
                return {
                    message: "Your session has expired. Sign in again.",
                    unauthorized: true,
                    refreshList: false,
                };
            case 403:
                return {
                    message: "You do not have permission to reissue activation codes.",
                    unauthorized: false,
                    refreshList: false,
                };
            case 404:
                return {
                    message: "This staff account no longer exists. The list has been refreshed.",
                    unauthorized: false,
                    refreshList: true,
                };
            case 409:
                return {
                    message: "The activation-code request conflicts with the account's current state. The list has been refreshed.",
                    unauthorized: false,
                    refreshList: true,
                };
            case 429:
                return {
                    message: error.retryAfter
                        ? `Too many requests. Try again in ${error.retryAfter} seconds.`
                        : "Too many requests. Please wait before trying again.",
                    unauthorized: false,
                    refreshList: false,
                };
            case 503:
                return {
                    message: "The staff account service is temporarily unavailable. Please try again.",
                    unauthorized: false,
                    refreshList: false,
                };
            default:
                return {
                    message: "The activation code could not be reissued. Please try again.",
                    unauthorized: false,
                    refreshList: false,
                };
        }
    }

    return {
        message: "A network error occurred. Check the connection and try again.",
        unauthorized: false,
        refreshList: false,
    };
}

export async function reissueStaffActivationCode(
    staffAccountId: number,
): Promise<ReissuedStaffActivationCodeResponse> {
    if (!Number.isSafeInteger(staffAccountId) || staffAccountId <= 0) {
        throw new Error("Invalid staff account ID");
    }
    const response = await apiPost<unknown>(
        `/admin/staff-accounts/${staffAccountId}/activation-code`,
    );
    if (!isReissuedActivationCodeResponse(response, staffAccountId)) {
        throw new ApiError(502, "Invalid activation-code response");
    }
    return response;
}

function isReissuedActivationCodeResponse(
    value: unknown,
    staffAccountId: number,
): value is ReissuedStaffActivationCodeResponse {
    if (!value || typeof value !== "object" || Array.isArray(value)) {
        return false;
    }
    return "staffAccountId" in value
        && value.staffAccountId === staffAccountId
        && "activationCode" in value
        && typeof value.activationCode === "string"
        && value.activationCode.length > 0
        && "expiresAt" in value
        && typeof value.expiresAt === "string"
        && !Number.isNaN(new Date(value.expiresAt).getTime());
}

function formatCreatedAt(value: string): string {
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? "Date unavailable" : date.toLocaleString();
}

export function StaffAccountListView({
    status,
    onStatusChange,
    loading,
    errorMessage,
    result,
    onRetry,
    onPrevious,
    onNext,
    reissueConfirmationId,
    reissuingId,
    reissueError,
    onRequestReissue,
    onCancelReissue,
    onConfirmReissue,
}: {
    status: StaffStatusFilter;
    onStatusChange: (status: StaffStatusFilter) => void;
    loading: boolean;
    errorMessage: string;
    result: StaffAccountPageResponse | null;
    onRetry: () => void;
    onPrevious: () => void;
    onNext: () => void;
    reissueConfirmationId: number | null;
    reissuingId: number | null;
    reissueError: string;
    onRequestReissue: (account: StaffAccountSummary) => void;
    onCancelReissue: () => void;
    onConfirmReissue: (staffAccountId: number) => void;
}) {
    const hasPreviousPage = result !== null && result.page > 0;
    const hasNextPage = result !== null && result.page + 1 < result.totalPages;

    return (
        <section className="staff-list-section" aria-labelledby="staff-list-heading">
            <div className="staff-list-header">
                <div>
                    <h3 id="staff-list-heading">Staff accounts</h3>
                    <p>View DOCTOR and MANAGER accounts.</p>
                </div>
                <div className="staff-list-filter">
                    <label htmlFor="staff-status-filter">Account status</label>
                    <select
                        id="staff-status-filter"
                        value={status}
                        onChange={(event) => onStatusChange(event.target.value as StaffStatusFilter)}
                    >
                        {STAFF_STATUS_FILTERS.map((filter) => (
                            <option key={filter.value} value={filter.value}>
                                {filter.label}
                            </option>
                        ))}
                    </select>
                </div>
            </div>

            {loading && (
                <p className="staff-list-state" role="status" aria-live="polite">
                    Loading staff accounts...
                </p>
            )}

            {!loading && errorMessage && (
                <div className="staff-list-error" role="alert">
                    <p>{errorMessage}</p>
                    <button type="button" className="secondary-button" onClick={onRetry}>
                        Retry
                    </button>
                </div>
            )}

            {!loading && result && result.content.length === 0 && (
                <p className="staff-list-state" role="status">
                    No staff accounts found for this status.
                </p>
            )}

            {!loading && reissueError && (
                <p className="staff-list-error" role="alert">{reissueError}</p>
            )}

            {!loading && result && result.content.length > 0 && (
                <>
                    <div className="staff-table-scroll">
                        <table className="staff-table">
                            <caption className="staff-table-caption">
                                Staff accounts, page {result.page + 1} of {Math.max(result.totalPages, 1)}
                            </caption>
                            <thead>
                                <tr>
                                    <th scope="col">Display name</th>
                                    <th scope="col">Email</th>
                                    <th scope="col">Role</th>
                                    <th scope="col">Account status</th>
                                    <th scope="col">Created</th>
                                    <th scope="col">Actions</th>
                                </tr>
                            </thead>
                            <tbody>
                                {result.content.map((account) => (
                                    <tr key={account.id}>
                                        <td data-label="Display name">{account.displayName}</td>
                                        <td data-label="Email">{account.email}</td>
                                        <td data-label="Role">{account.role}</td>
                                        <td data-label="Account status">{account.accountStatus}</td>
                                        <td data-label="Created">{formatCreatedAt(account.createdAt)}</td>
                                        <td data-label="Actions">
                                            {canReissueStaffAccount(account) && (
                                                <>
                                                    <button
                                                        type="button"
                                                        className="secondary-button"
                                                        onClick={() => onRequestReissue(account)}
                                                        disabled={reissuingId !== null}
                                                        aria-label={`Reissue activation code for ${account.displayName}`}
                                                        aria-expanded={reissueConfirmationId === account.id}
                                                        aria-controls={`staff-reissue-confirm-${account.id}`}
                                                    >
                                                        Reissue code
                                                    </button>
                                                    {reissueConfirmationId === account.id && (
                                                        <div
                                                            className="staff-reissue-confirmation"
                                                            role="group"
                                                            aria-labelledby={`staff-reissue-confirm-${account.id}`}
                                                        >
                                                            <h4 id={`staff-reissue-confirm-${account.id}`}>
                                                                Reissue activation code?
                                                            </h4>
                                                            <p>
                                                                A new code will be generated and the previous code will become invalid.
                                                                Transfer the replacement securely; it will be displayed only once.
                                                            </p>
                                                            <div className="staff-code-actions">
                                                                <button
                                                                    type="button"
                                                                    className="secondary-button"
                                                                    onClick={onCancelReissue}
                                                                    disabled={reissuingId !== null}
                                                                >
                                                                    Cancel
                                                                </button>
                                                                <button
                                                                    type="button"
                                                                    className="primary-button"
                                                                    onClick={() => onConfirmReissue(account.id)}
                                                                    disabled={reissuingId !== null}
                                                                >
                                                                    {reissuingId === account.id ? "Reissuing..." : "Confirm"}
                                                                </button>
                                                            </div>
                                                        </div>
                                                    )}
                                                </>
                                            )}
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                    <div className="staff-pagination">
                        <p aria-live="polite">
                            {result.totalElements} staff account{result.totalElements === 1 ? "" : "s"}
                        </p>
                        <div className="staff-pagination-controls">
                            <button
                                type="button"
                                className="secondary-button"
                                disabled={!hasPreviousPage || loading}
                                onClick={onPrevious}
                                aria-label="Previous page of staff accounts"
                            >
                                Previous
                            </button>
                            <span>Page {result.page + 1} of {Math.max(result.totalPages, 1)}</span>
                            <button
                                type="button"
                                className="secondary-button"
                                disabled={!hasNextPage || loading}
                                onClick={onNext}
                                aria-label="Next page of staff accounts"
                            >
                                Next
                            </button>
                        </div>
                    </div>
                </>
            )}
        </section>
    );
}

export default function StaffAccountList({
    refreshVersion,
    onUnauthorized,
    onReissued,
    onRefreshList,
    onReissueStarting,
}: {
    refreshVersion: number;
    onUnauthorized: () => void;
    onReissued: (response: ReissuedStaffActivationCodeResponse) => void;
    onRefreshList: () => void;
    onReissueStarting: (staffAccountId: number) => void;
}) {
    const router = useRouter();
    const [navigation, dispatchNavigation] = useReducer(staffListNavigationReducer, {
        page: 0,
        status: "ALL",
    });
    const [retryVersion, setRetryVersion] = useState(0);
    const [resultState, setResultState] = useState<{
        requestKey: string;
        value: StaffAccountPageResponse;
    } | null>(null);
    const [errorState, setErrorState] = useState<{
        requestKey: string;
        message: string;
    } | null>(null);
    const [reissueConfirmationId, setReissueConfirmationId] = useState<number | null>(null);
    const [reissuingId, setReissuingId] = useState<number | null>(null);
    const [reissueError, setReissueError] = useState("");
    const reissueInFlight = useRef<number | null>(null);
    const { page, status } = navigation;
    const requestKey = `${page}:${status}:${refreshVersion}:${retryVersion}`;

    useEffect(() => {
        let current = true;

        void fetchStaffAccountPage(page, status)
            .then((response) => {
                if (current) {
                    setResultState({ requestKey, value: response });
                }
            })
            .catch((error: unknown) => {
                if (!current) {
                    return;
                }
                const handled = staffListErrorMessage(error);
                if (handled.unauthorized) {
                    onUnauthorized();
                    router.replace("/login");
                    router.refresh();
                } else {
                    setErrorState({ requestKey, message: handled.message });
                }
            });

        return () => {
            current = false;
        };
    }, [onUnauthorized, page, refreshVersion, requestKey, retryVersion, router, status]);

    const result = resultState?.requestKey === requestKey ? resultState.value : null;
    const errorMessage = errorState?.requestKey === requestKey ? errorState.message : "";
    const loading = result === null && errorMessage.length === 0;

    function requestReissue(account: StaffAccountSummary) {
        if (canReissueStaffAccount(account) && canStartStaffReissue(reissueInFlight.current)) {
            setReissueError("");
            setReissueConfirmationId(account.id);
        }
    }

    function clearReissuePrompt() {
        setReissueConfirmationId(null);
        setReissueError("");
    }

    function previousPage() {
        clearReissuePrompt();
        dispatchNavigation({ type: "previous" });
    }

    function nextPage() {
        clearReissuePrompt();
        dispatchNavigation({
            type: "next",
            totalPages: result?.totalPages ?? 0,
        });
    }

    function changeStatus(value: StaffStatusFilter) {
        clearReissuePrompt();
        dispatchNavigation({ type: "status", status: value });
    }

    async function confirmReissue(staffAccountId: number) {
        const account = result?.content.find((item) => item.id === staffAccountId);
        if (
            reissueConfirmationId !== staffAccountId
            || !account
            || !canReissueStaffAccount(account)
            || !canStartStaffReissue(reissueInFlight.current)
        ) {
            return;
        }

        onReissueStarting(staffAccountId);
        reissueInFlight.current = staffAccountId;
        setReissuingId(staffAccountId);
        setReissueError("");
        try {
            const response = await reissueStaffActivationCode(staffAccountId);
            setReissueConfirmationId(null);
            onReissued(response);
        } catch (error) {
            const handled = reissueStaffErrorMessage(error);
            setReissueError(handled.message);
            if (handled.unauthorized) {
                onUnauthorized();
                router.replace("/login");
                router.refresh();
            } else if (handled.refreshList) {
                onRefreshList();
            }
        } finally {
            reissueInFlight.current = null;
            setReissuingId(null);
        }
    }

    return (
        <StaffAccountListView
            status={status}
            onStatusChange={changeStatus}
            loading={loading}
            errorMessage={errorMessage}
            result={result}
            onRetry={() => setRetryVersion((current) => current + 1)}
            onPrevious={previousPage}
            onNext={nextPage}
            reissueConfirmationId={reissueConfirmationId}
            reissuingId={reissuingId}
            reissueError={reissueError}
            onRequestReissue={requestReissue}
            onCancelReissue={() => {
                if (reissuingId === null) {
                    setReissueConfirmationId(null);
                }
            }}
            onConfirmReissue={(staffAccountId) => void confirmReissue(staffAccountId)}
        />
    );
}
