import { ApiError, apiGet, apiPatch, apiPost } from "@/lib/api";

export type SessionType = "PHYSICAL" | "ONLINE";

export type AppointmentStatus =
    | "BOOKED"
    | "ARRIVED"
    | "IN_CONSULTATION"
    | "COMPLETED"
    | "CANCELLED"
    | "NO_SHOW";

export interface PageResponse<T> {
    content: T[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
}

export interface BookableSession {
    sessionId: number;
    sessionDate: string;
    startTime: string;
    endTime: string;
    sessionType: SessionType;
    sessionStatus: "OPEN" | "SCHEDULED";
    maxPatients: number;
    minutesPerPatient: number;
    fee: number;
    delayMinutes: number;
    availableAppointments: number;
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    roomId: number | null;
    roomNumber: string | null;
    roomLocation: string | null;
    reason?: string | null;
    nowServing?: number | null;
    patientsAhead?: number | null;
}

export interface CustomerAppointment {
    appointmentId: number;
    sessionId: number;
    bookingReference: string;
    appointmentNumber: number;
    status: AppointmentStatus;
    paymentStatus: string;
    bookedAt: string;
    estimatedTime: string;
    sessionDate: string;
    startTime: string;
    endTime: string;
    sessionType: SessionType;
    sessionStatus: string;
    fee: number;
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    roomId: number | null;
    roomNumber: string | null;
    roomLocation: string | null;
    reason?: string | null;
    nowServing?: number | null;
    patientsAhead?: number | null;
}

export interface DoctorQueueItem {
    appointmentId: number;
    sessionId: number;
    patientId: number;
    appointmentNumber: number;
    status: AppointmentStatus;
    sessionType: SessionType;
}

export interface CustomerConsultationSummary {
    appointmentId: number;
    sessionId?: number | null;
    bookingReference: string;
    appointmentNumber: number;
    appointmentStatus: AppointmentStatus;
    sessionDate: string;
    startTime: string;
    endTime: string;
    sessionType: SessionType;
    doctorName: string;
    specialisationName: string;
    reason: string | null;
    consultationRecorded: boolean;
    diagnosis: string | null;
    advice: string | null;
    prescription: string | null;
    startedAt: string | null;
    endedAt: string | null;
}

export interface CustomerChatMessage {
    id: number;
    senderRole: "CUSTOMER" | "DOCTOR";
    ownMessage: boolean;
    message: string;
    sentAt: string;
}

export interface CustomerChatHistory {
    appointmentId: number;
    appointmentStatus: AppointmentStatus;
    canSendMessages: boolean;
    messages: CustomerChatMessage[];
}

export interface CustomerFeedback {
    id: number;
    appointmentId: number;
    rating: number;
    comment: string | null;
    status: string;
    createdAt: string;
}

export const BOOKING_PAGE_SIZE = 20;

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

function isValidDate(value: unknown): value is string {
    if (typeof value !== "string") {
        return false;
    }
    const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
    if (!parts) {
        return false;
    }
    const year = Number(parts[1]);
    const month = Number(parts[2]);
    const day = Number(parts[3]);
    const date = new Date(0);
    date.setUTCHours(0, 0, 0, 0);
    date.setUTCFullYear(year, month - 1, day);
    return date.getUTCFullYear() === year
        && date.getUTCMonth() === month - 1
        && date.getUTCDate() === day;
}

function isValidTime(value: unknown): value is string {
    return typeof value === "string"
        && /^(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d{1,9})?$/.test(value);
}

function isValidOffsetDateTime(value: unknown): value is string {
    if (typeof value !== "string") {
        return false;
    }
    const pattern = /^(\d{4}-\d{2}-\d{2})T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d{1,9})?(Z|([+-])(\d{2}):(\d{2}))$/;
    const parts = pattern.exec(value);
    if (!parts || !isValidDate(parts[1])) {
        return false;
    }
    const offsetHour = parts[4] ? Number(parts[4]) : 0;
    const offsetMinute = parts[5] ? Number(parts[5]) : 0;
    return offsetHour <= 18
        && offsetMinute <= 59
        && (offsetHour !== 18 || offsetMinute === 0)
        && !Number.isNaN(Date.parse(value));
}

function isSessionType(value: unknown): value is SessionType {
    return value === "PHYSICAL" || value === "ONLINE";
}

function isAppointmentStatus(value: unknown): value is AppointmentStatus {
    return value === "BOOKED"
        || value === "ARRIVED"
        || value === "IN_CONSULTATION"
        || value === "COMPLETED"
        || value === "CANCELLED"
        || value === "NO_SHOW";
}

function isNullablePositiveSafeInteger(value: unknown): value is number | null {
    return value === null || isPositiveSafeInteger(value);
}

function isNullableString(value: unknown): value is string | null {
    return value === null || isNonEmptyString(value);
}

function isMoney(value: unknown): value is number {
    return typeof value === "number" && Number.isFinite(value) && value >= 0;
}

export function isBookableSession(value: unknown): value is BookableSession {
    return isRecord(value)
        && isPositiveSafeInteger(value.sessionId)
        && isValidDate(value.sessionDate)
        && isValidTime(value.startTime)
        && isValidTime(value.endTime)
        && isSessionType(value.sessionType)
        && (value.sessionStatus === "OPEN" || value.sessionStatus === "SCHEDULED")
        && isPositiveSafeInteger(value.maxPatients)
        && isPositiveSafeInteger(value.minutesPerPatient)
        && isMoney(value.fee)
        && isNonNegativeSafeInteger(value.delayMinutes)
        && isNonNegativeSafeInteger(value.availableAppointments)
        && value.availableAppointments <= value.maxPatients
        && isPositiveSafeInteger(value.doctorId)
        && isNonEmptyString(value.doctorName)
        && isNonEmptyString(value.specialisationName)
        && isNullablePositiveSafeInteger(value.roomId)
        && isNullableString(value.roomNumber)
        && isNullableString(value.roomLocation)
        && (value.reason === undefined || value.reason === null || typeof value.reason === "string")
        && (value.nowServing === undefined || isNullablePositiveSafeInteger(value.nowServing))
        && (value.patientsAhead === undefined || value.patientsAhead === null || isNonNegativeSafeInteger(value.patientsAhead))
        && (value.sessionType !== "PHYSICAL" || value.roomId !== null);
}

export function isCustomerAppointment(value: unknown): value is CustomerAppointment {
    return isRecord(value)
        && isPositiveSafeInteger(value.appointmentId)
        && isPositiveSafeInteger(value.sessionId)
        && isNonEmptyString(value.bookingReference)
        && isPositiveSafeInteger(value.appointmentNumber)
        && isAppointmentStatus(value.status)
        && isNonEmptyString(value.paymentStatus)
        && isValidOffsetDateTime(value.bookedAt)
        && isValidOffsetDateTime(value.estimatedTime)
        && isValidDate(value.sessionDate)
        && isValidTime(value.startTime)
        && isValidTime(value.endTime)
        && isSessionType(value.sessionType)
        && isNonEmptyString(value.sessionStatus)
        && isMoney(value.fee)
        && isPositiveSafeInteger(value.doctorId)
        && isNonEmptyString(value.doctorName)
        && isNonEmptyString(value.specialisationName)
        && isNullablePositiveSafeInteger(value.roomId)
        && isNullableString(value.roomNumber)
        && isNullableString(value.roomLocation)
        && (value.reason === undefined || value.reason === null || typeof value.reason === "string")
        && (value.nowServing === undefined || isNullablePositiveSafeInteger(value.nowServing))
        && (value.patientsAhead === undefined || value.patientsAhead === null || isNonNegativeSafeInteger(value.patientsAhead))
        && (value.sessionType !== "PHYSICAL" || value.roomId !== null);
}

export function isDoctorQueueItem(value: unknown): value is DoctorQueueItem {
    return isRecord(value)
        && isPositiveSafeInteger(value.appointmentId)
        && isPositiveSafeInteger(value.sessionId)
        && isPositiveSafeInteger(value.patientId)
        && isPositiveSafeInteger(value.appointmentNumber)
        && isAppointmentStatus(value.status)
        && isSessionType(value.sessionType);
}

export function isPageResponse<T>(
    value: unknown,
    expectedPage: number,
    expectedSize: number,
    isItem: (item: unknown) => item is T,
    getId: (item: T) => number,
): value is PageResponse<T> {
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
    for (const item of value.content) {
        if (!isItem(item) || seenIds.has(getId(item))) {
            return false;
        }
        seenIds.add(getId(item));
    }
    return true;
}

export function bookableSessionsEndpoint(
    page: number,
    filters: { date?: string; type?: SessionType; doctorId?: number; specialisationId?: number },
): string {
    const query = new URLSearchParams({
        page: String(normalizePage(page)),
        size: String(BOOKING_PAGE_SIZE),
    });
    if (filters.date) {
        query.set("date", filters.date);
    }
    if (filters.type) {
        query.set("type", filters.type);
    }
    if (filters.doctorId && isPositiveSafeInteger(filters.doctorId)) {
        query.set("doctorId", String(filters.doctorId));
    }
    if (filters.specialisationId && isPositiveSafeInteger(filters.specialisationId)) {
        query.set("specialisationId", String(filters.specialisationId));
    }
    return `/sessions?${query.toString()}`;
}

export function appointmentHistoryEndpoint(page: number): string {
    return `/appointments/me?page=${normalizePage(page)}&size=${BOOKING_PAGE_SIZE}`;
}

export function doctorQueueEndpoint(sessionId: number, page: number): string {
    if (!isPositiveSafeInteger(sessionId)) {
        throw new Error("Invalid session ID");
    }
    return `/doctor/sessions/${sessionId}/appointments?page=${normalizePage(page)}&size=${BOOKING_PAGE_SIZE}`;
}

export async function fetchBookableSessions(
    page: number,
    filters: { date?: string; type?: SessionType; doctorId?: number; specialisationId?: number },
): Promise<PageResponse<BookableSession>> {
    const requestedPage = normalizePage(page);
    const result = await apiGet<unknown>(bookableSessionsEndpoint(requestedPage, filters));
    if (!isPageResponse(result, requestedPage, BOOKING_PAGE_SIZE, isBookableSession, (item) => item.sessionId)) {
        throw new ApiError(502, "Invalid session discovery response");
    }
    return result;
}

export async function fetchAppointmentHistory(
    page: number,
): Promise<PageResponse<CustomerAppointment>> {
    const requestedPage = normalizePage(page);
    const result = await apiGet<unknown>(appointmentHistoryEndpoint(requestedPage));
    if (!isPageResponse(result, requestedPage, BOOKING_PAGE_SIZE, isCustomerAppointment, (item) => item.appointmentId)) {
        throw new ApiError(502, "Invalid appointment history response");
    }
    return result;
}

export async function createAppointment(sessionId: number, reason: string): Promise<CustomerAppointment> {
    if (!isPositiveSafeInteger(sessionId)) {
        throw new Error("Invalid session ID");
    }
    const trimmedReason = reason.trim();
    if (trimmedReason.length < 3 || trimmedReason.length > 500) {
        throw new Error("Reason for visit must be between 3 and 500 characters");
    }
    const result = await apiPost<unknown>("/appointments", {
        sessionId,
        reason: trimmedReason,
    });
    if (!isCustomerAppointment(result)) {
        throw new ApiError(502, "Invalid booking response");
    }
    return result;
}

export async function cancelAppointment(appointmentId: number): Promise<void> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    await apiPost<void>(`/appointments/${appointmentId}/cancel`);
}

export async function fetchDoctorQueue(
    sessionId: number,
    page: number,
): Promise<PageResponse<DoctorQueueItem>> {
    const requestedPage = normalizePage(page);
    const result = await apiGet<unknown>(doctorQueueEndpoint(sessionId, requestedPage));
    if (!isPageResponse(result, requestedPage, BOOKING_PAGE_SIZE, isDoctorQueueItem, (item) => item.appointmentId)) {
        throw new ApiError(502, "Invalid doctor queue response");
    }
    return result;
}

export async function updateDoctorAppointmentStatus(
    appointmentId: number,
    status: AppointmentStatus,
): Promise<void> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    await apiPatch<void>(`/doctor/appointments/${appointmentId}/status`, { status });
}

export function normalizePage(page: number): number {
    return Number.isSafeInteger(page) && page >= 0 ? page : 0;
}

export async function fetchConsultationSummary(
    appointmentId: number,
): Promise<CustomerConsultationSummary> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    return apiGet<CustomerConsultationSummary>(`/appointments/${appointmentId}/consultation`);
}

export async function fetchChatMessages(
    appointmentId: number,
): Promise<CustomerChatHistory> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    return apiGet<CustomerChatHistory>(`/appointments/${appointmentId}/messages`);
}

export async function sendChatMessage(
    appointmentId: number,
    message: string,
): Promise<CustomerChatMessage> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    const trimmed = message.trim();
    if (!trimmed || trimmed.length > 1000) {
        throw new Error("Message must be between 1 and 1000 characters");
    }
    return apiPost<CustomerChatMessage>(`/appointments/${appointmentId}/messages`, {
        message: trimmed,
    });
}

export async function fetchAppointmentFeedback(
    appointmentId: number,
): Promise<CustomerFeedback | null> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    try {
        return await apiGet<CustomerFeedback>(`/appointments/${appointmentId}/feedback`);
    } catch (error) {
        if (error instanceof ApiError && error.status === 404) {
            return null;
        }
        throw error;
    }
}

export async function submitAppointmentFeedback(
    appointmentId: number,
    rating: number,
    comment?: string,
): Promise<CustomerFeedback> {
    if (!isPositiveSafeInteger(appointmentId)) {
        throw new Error("Invalid appointment ID");
    }
    if (!Number.isSafeInteger(rating) || rating < 1 || rating > 5) {
        throw new Error("Rating must be between 1 and 5");
    }
    const trimmedComment = comment?.trim() || undefined;
    return apiPost<CustomerFeedback>(`/appointments/${appointmentId}/feedback`, {
        rating,
        comment: trimmedComment ?? null,
    });
}
