import type {
    CreatedStaffAccountResponse,
    StaffAccountPageResponse,
    StaffAccountSummary,
} from "@/lib/staff-contract";

function isRecord(value: unknown): value is Record<string, unknown> {
    return value !== null && typeof value === "object" && !Array.isArray(value);
}

function isNonEmptyString(value: unknown): value is string {
    return typeof value === "string" && value.trim().length > 0;
}

function isPositiveSafeInteger(value: unknown): value is number {
    return typeof value === "number" && Number.isSafeInteger(value) && value > 0;
}

function isNonNegativeSafeInteger(value: unknown): value is number {
    return typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
}

export function isValidStaffDateTime(value: unknown): value is string {
    if (typeof value !== "string") {
        return false;
    }

    const parts = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.\d{1,9})?(Z|([+-])(\d{2}):(\d{2}))$/.exec(value);
    if (!parts) {
        return false;
    }

    const year = Number(parts[1]);
    const month = Number(parts[2]);
    const day = Number(parts[3]);
    const hour = Number(parts[4]);
    const minute = Number(parts[5]);
    const second = Number(parts[6]);
    const offsetHour = parts[8] ? Number(parts[9]) : 0;
    const offsetMinute = parts[8] ? Number(parts[10]) : 0;
    const leapYear = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
    const daysInMonth = [
        31,
        leapYear ? 29 : 28,
        31,
        30,
        31,
        30,
        31,
        31,
        30,
        31,
        30,
        31,
    ];

    return month >= 1
        && month <= 12
        && day >= 1
        && day <= daysInMonth[month - 1]
        && hour <= 23
        && minute <= 59
        && second <= 59
        && offsetHour <= 18
        && offsetMinute <= 59
        && (offsetHour !== 18 || offsetMinute === 0)
        && !Number.isNaN(Date.parse(value));
}

export function isCreatedStaffAccountResponse(
    value: unknown,
): value is CreatedStaffAccountResponse {
    return isRecord(value)
        && isPositiveSafeInteger(value.id)
        && isNonEmptyString(value.displayName)
        && isNonEmptyString(value.email)
        && (value.role === "DOCTOR" || value.role === "MANAGER")
        && value.accountStatus === "PENDING_ACTIVATION"
        && isNonEmptyString(value.activationCode)
        && isValidStaffDateTime(value.expiresAt);
}

function isStaffAccountSummary(value: unknown): value is StaffAccountSummary {
    return isRecord(value)
        && isPositiveSafeInteger(value.id)
        && isNonEmptyString(value.displayName)
        && isNonEmptyString(value.email)
        && (value.role === "DOCTOR" || value.role === "MANAGER")
        && (value.accountStatus === "PENDING_ACTIVATION"
            || value.accountStatus === "ACTIVE"
            || value.accountStatus === "DEACTIVATED")
        && isValidStaffDateTime(value.createdAt);
}

export function isStaffAccountPageResponse(
    value: unknown,
    expectedPage: number,
    expectedSize: number,
): value is StaffAccountPageResponse {
    if (
        !isRecord(value)
        || !Array.isArray(value.content)
        || !isNonNegativeSafeInteger(value.page)
        || !isPositiveSafeInteger(value.size)
        || value.size > 100
        || !isNonNegativeSafeInteger(value.totalElements)
        || !isNonNegativeSafeInteger(value.totalPages)
        || value.page !== expectedPage
        || value.size !== expectedSize
        || value.totalPages !== Math.ceil(value.totalElements / value.size)
        || value.content.length > value.size
        || value.content.length > value.totalElements
    ) {
        return false;
    }

    if (
        (value.totalPages === 0 && (value.page !== 0 || value.totalElements !== 0))
        || (value.totalPages > 0 && value.page >= value.totalPages)
    ) {
        return false;
    }

    const seenIds = new Set<number>();
    for (const account of value.content) {
        if (!isStaffAccountSummary(account) || seenIds.has(account.id)) {
            return false;
        }
        seenIds.add(account.id);
    }
    return true;
}
