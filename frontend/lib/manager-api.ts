import { ApiError, apiDelete, apiGet, apiPatch, apiPost, apiPut } from "@/lib/api";

export interface PageResponse<T> {
    content: T[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
}

export interface ManagerStatusUpdateRequest {
    active: boolean;
}

// ============================================================================
// MN-01: Specialisations, Rooms, and Doctor Profiles
// ============================================================================

export interface ManagerSpecialisation {
    id: number;
    name: string;
    description: string | null;
    active: boolean;
}

export interface ManagerSpecialisationRequest {
    name: string;
    description?: string | null;
    active?: boolean | null;
}

export interface ManagerSpecialisationsQuery {
    page?: number;
    size?: number;
    active?: boolean;
    search?: string;
}

export interface ManagerRoom {
    id: number;
    roomNumber: string;
    location: string | null;
    active: boolean;
}

export interface ManagerRoomRequest {
    roomNumber: string;
    location?: string | null;
    active?: boolean | null;
}

export interface ManagerRoomsQuery {
    page?: number;
    size?: number;
    active?: boolean;
    search?: string;
}

export interface EligibleDoctorUser {
    id: number;
    accountStatus: string;
    displayName: string | null;
}

export interface ManagerDoctor {
    id: number;
    userId: number;
    specialisationId: number;
    specialisationName: string;
    displayName: string;
    slmcNumber: string;
    qualifications: string | null;
    consultationFee: number;
    bio: string | null;
    active: boolean;
}

export interface CreateManagerDoctorRequest {
    userId: number;
    specialisationId: number;
    displayName: string;
    slmcNumber: string;
    qualifications?: string | null;
    consultationFee: number;
    bio?: string | null;
    active?: boolean | null;
}

export interface UpdateManagerDoctorRequest {
    specialisationId: number;
    displayName: string;
    slmcNumber: string;
    qualifications?: string | null;
    consultationFee: number;
    bio?: string | null;
    active?: boolean | null;
}

export interface ManagerDoctorsQuery {
    page?: number;
    size?: number;
    active?: boolean;
    specialisationId?: number;
    search?: string;
}

// ============================================================================
// MN-02: Clinic Sessions, Delays & Cancellations
// ============================================================================

export type ManagerSessionType = "PHYSICAL" | "ONLINE";

export type ManagerSessionStatus =
    | "OPEN"
    | "SCHEDULED"
    | "IN_PROGRESS"
    | "COMPLETED"
    | "CANCELLED";

export interface ManagerSession {
    id: number;
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    roomId: number | null;
    roomNumber: string | null;
    sessionDate: string;
    startTime: string;
    endTime: string;
    sessionType: ManagerSessionType;
    minutesPerPatient: number;
    maxPatients: number;
    fee: number;
    bookedCount: number;
    status: ManagerSessionStatus;
    delayMinutes: number;
    currentAppointmentNumber: number;
    remainingSlots?: number;
}

export function initialNowServingBySessionId(
    sessions: ManagerSession[],
): Record<number, number> {
    return Object.fromEntries(
        sessions
            .filter((session) => session.currentAppointmentNumber > 0)
            .map((session) => [session.id, session.currentAppointmentNumber]),
    );
}

export interface CreateManagerSessionRequest {
    doctorId: number;
    roomId?: number | null;
    sessionDate: string;
    startTime: string;
    endTime: string;
    sessionType: ManagerSessionType;
    minutesPerPatient: number;
    maxPatients: number;
    fee: number;
}

export type UpdateManagerSessionRequest = CreateManagerSessionRequest;

export interface DelayManagerSessionRequest {
    delayMinutes: number;
    delayReason?: string | null;
}

export interface CancelManagerSessionRequest {
    cancelledReason?: string | null;
}

export interface ManagerSessionsQuery {
    page?: number;
    size?: number;
    date?: string;
    doctorId?: number;
    roomId?: number;
    status?: ManagerSessionStatus;
}

// ============================================================================
// MN-03: Reception Operations
// ============================================================================

export type ManagerAppointmentStatus =
    | "BOOKED"
    | "ARRIVED"
    | "IN_CONSULTATION"
    | "COMPLETED"
    | "NO_SHOW"
    | "CANCELLED";

export type ManagerPaymentMethod = "CASH" | "CARD";

export interface ManagerReceptionAppointment {
    appointmentId: number;
    appointmentNumber: number;
    sessionId: number;
    sessionDate: string | null;
    sessionStartTime: string | null;
    doctorName: string;
    specialisationName: string;
    roomNumber: string | null;
    patientUserId: number | null;
    patientName: string | null;
    patientPhone: string | null;
    status: ManagerAppointmentStatus;
    paymentStatus: string;
    amount: number | null;
    paymentMethod: ManagerPaymentMethod | null;
    paidAt: string | null;
    estimatedTime: string | null;
}

export interface RecordManagerPaymentRequest {
    amount: number;
    paymentMethod: ManagerPaymentMethod;
    paymentStatus?: "PAID" | "PENDING";
}

export interface CreateWalkInAppointmentRequest {
    sessionId: number;
    patientUserId: number;
    reason?: string | null;
}

export interface ManagerReceptionAppointmentsQuery {
    page?: number;
    size?: number;
    date?: string;
    sessionId?: number;
    status?: ManagerAppointmentStatus;
    appointmentNumber?: number;
}

// ============================================================================
// MN-04: Operational Reports
// ============================================================================

export interface DailyRevenueDayItem {
    date: string;
    paidAppointmentsCount: number;
    totalRevenue: number;
    cashRevenue: number;
    cardRevenue: number;
}

export interface ManagerDailyRevenueReport {
    fromDate: string;
    toDate: string;
    totalPaidAppointments: number;
    totalRevenue: number;
    totalCashRevenue: number;
    totalCardRevenue: number;
    dailyBreakdown: DailyRevenueDayItem[];
}

export interface ManagerDailyRevenueQuery {
    fromDate?: string;
    toDate?: string;
}

export interface DoctorLoadReportItem {
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    sessionCount: number;
    totalCapacity: number;
    bookedCount: number;
    completedCount: number;
    noShowCount: number;
    utilizationPercentage: number;
}

export interface ManagerDoctorLoadReport {
    fromDate: string;
    toDate: string;
    items: DoctorLoadReportItem[];
}

export interface ManagerDoctorLoadQuery {
    fromDate?: string;
    toDate?: string;
    doctorId?: number;
}

// ============================================================================
// Error Extraction & Query Helpers
// ============================================================================

export interface ManagerApiErrorInfo {
    status: number | null;
    message: string;
    fieldErrors: Record<string, string>;
    unauthorized: boolean;
}

export function extractManagerApiError(
    error: unknown,
    fallbackMessage = "Unable to complete the request. Please try again.",
): ManagerApiErrorInfo {
    if (error instanceof ApiError) {
        if (error.status === 401) {
            return {
                status: 401,
                message: "Your session has expired. Sign in again.",
                fieldErrors: {},
                unauthorized: true,
            };
        }
        if (error.status === 403) {
            return {
                status: 403,
                message: "You do not have manager permission to perform this action.",
                fieldErrors: {},
                unauthorized: false,
            };
        }
        const safeMessage = error.message && error.message.trim().length > 0
            ? error.message.trim()
            : fallbackMessage;
        return {
            status: error.status,
            message: safeMessage,
            fieldErrors: error.fieldErrors ? { ...error.fieldErrors } : {},
            unauthorized: false,
        };
    }

    return {
        status: null,
        message: fallbackMessage,
        fieldErrors: {},
        unauthorized: false,
    };
}

function buildQueryString(
    params: Record<string, string | number | boolean | undefined | null>,
): string {
    const searchParams = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) {
        if (value === undefined || value === null) {
            continue;
        }
        if (typeof value === "string") {
            const trimmed = value.trim();
            if (!trimmed) {
                continue;
            }
            searchParams.set(key, trimmed);
        } else {
            searchParams.set(key, String(value));
        }
    }
    const serialized = searchParams.toString();
    return serialized ? `?${serialized}` : "";
}

// ============================================================================
// MN-01 API Functions
// ============================================================================

export function listSpecialisations(
    query: ManagerSpecialisationsQuery = {},
): Promise<PageResponse<ManagerSpecialisation>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerSpecialisation>>(`/manager/specialisations${qs}`);
}

export function createSpecialisation(
    request: ManagerSpecialisationRequest,
): Promise<ManagerSpecialisation> {
    return apiPost<ManagerSpecialisation>("/manager/specialisations", request);
}

export function updateSpecialisation(
    id: number,
    request: ManagerSpecialisationRequest,
): Promise<ManagerSpecialisation> {
    return apiPut<ManagerSpecialisation>(`/manager/specialisations/${id}`, request);
}

export function updateSpecialisationStatus(
    id: number,
    active: boolean,
): Promise<ManagerSpecialisation> {
    const payload: ManagerStatusUpdateRequest = { active };
    return apiPatch<ManagerSpecialisation>(`/manager/specialisations/${id}/status`, payload);
}

export function listRooms(
    query: ManagerRoomsQuery = {},
): Promise<PageResponse<ManagerRoom>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerRoom>>(`/manager/rooms${qs}`);
}

export function createRoom(request: ManagerRoomRequest): Promise<ManagerRoom> {
    return apiPost<ManagerRoom>("/manager/rooms", request);
}

export function updateRoom(id: number, request: ManagerRoomRequest): Promise<ManagerRoom> {
    return apiPut<ManagerRoom>(`/manager/rooms/${id}`, request);
}

export function updateRoomStatus(id: number, active: boolean): Promise<ManagerRoom> {
    const payload: ManagerStatusUpdateRequest = { active };
    return apiPatch<ManagerRoom>(`/manager/rooms/${id}/status`, payload);
}

export function listEligibleDoctorUsers(): Promise<EligibleDoctorUser[]> {
    return apiGet<EligibleDoctorUser[]>("/manager/doctors/eligible-users");
}

export function listDoctors(
    query: ManagerDoctorsQuery = {},
): Promise<PageResponse<ManagerDoctor>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerDoctor>>(`/manager/doctors${qs}`);
}

export function createDoctor(request: CreateManagerDoctorRequest): Promise<ManagerDoctor> {
    return apiPost<ManagerDoctor>("/manager/doctors", request);
}

export function updateDoctor(
    id: number,
    request: UpdateManagerDoctorRequest,
): Promise<ManagerDoctor> {
    return apiPut<ManagerDoctor>(`/manager/doctors/${id}`, request);
}

export function updateDoctorStatus(id: number, active: boolean): Promise<ManagerDoctor> {
    const payload: ManagerStatusUpdateRequest = { active };
    return apiPatch<ManagerDoctor>(`/manager/doctors/${id}/status`, payload);
}

// ============================================================================
// MN-02 API Functions
// ============================================================================

export function listSessions(
    query: ManagerSessionsQuery = {},
): Promise<PageResponse<ManagerSession>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerSession>>(`/manager/sessions${qs}`);
}

export function createSession(request: CreateManagerSessionRequest): Promise<ManagerSession> {
    return apiPost<ManagerSession>("/manager/sessions", request);
}

export function updateSession(
    id: number,
    request: UpdateManagerSessionRequest,
): Promise<ManagerSession> {
    return apiPut<ManagerSession>(`/manager/sessions/${id}`, request);
}

export function delaySession(
    id: number,
    request: DelayManagerSessionRequest,
): Promise<ManagerSession> {
    return apiPatch<ManagerSession>(`/manager/sessions/${id}/delay`, request);
}

export function cancelSession(
    id: number,
    request?: CancelManagerSessionRequest,
): Promise<ManagerSession> {
    return apiPatch<ManagerSession>(
        `/manager/sessions/${id}/cancel`,
        request ?? {},
    );
}

// ============================================================================
// MN-03 API Functions
// ============================================================================

export function listReceptionAppointments(
    query: ManagerReceptionAppointmentsQuery = {},
): Promise<PageResponse<ManagerReceptionAppointment>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerReceptionAppointment>>(`/manager/appointments${qs}`);
}

export function markAppointmentArrived(id: number): Promise<ManagerReceptionAppointment> {
    return apiPatch<ManagerReceptionAppointment>(`/manager/appointments/${id}/arrive`);
}

export function recordAppointmentPayment(
    id: number,
    request: RecordManagerPaymentRequest,
): Promise<ManagerReceptionAppointment> {
    return apiPost<ManagerReceptionAppointment>(`/manager/appointments/${id}/payment`, request);
}

export interface ManagerPatientSearchHit {
    userId: number;
    patientId: number;
    fullName: string;
    maskedPhone: string | null;
    maskedNic: string | null;
}

export function searchReceptionPatients(query: string): Promise<ManagerPatientSearchHit[]> {
    const qs = buildQueryString({ q: query.trim() });
    return apiGet<ManagerPatientSearchHit[]>(`/manager/appointments/patients${qs}`);
}

export function createWalkInAppointment(
    request: CreateWalkInAppointmentRequest,
): Promise<ManagerReceptionAppointment> {
    return apiPost<ManagerReceptionAppointment>("/manager/appointments/walk-in", request);
}

// ============================================================================
// MN-04 API Functions
// ============================================================================

export function getDailyRevenueReport(
    query: ManagerDailyRevenueQuery = {},
): Promise<ManagerDailyRevenueReport> {
    const qs = buildQueryString({ ...query });
    return apiGet<ManagerDailyRevenueReport>(`/manager/reports/daily-revenue${qs}`);
}

export function getDoctorLoadReport(
    query: ManagerDoctorLoadQuery = {},
): Promise<ManagerDoctorLoadReport> {
    const qs = buildQueryString({ ...query });
    return apiGet<ManagerDoctorLoadReport>(`/manager/reports/doctor-load${qs}`);
}

export interface DailyAppointmentSummaryItem {
    date: string;
    totalAppointments: number;
    completedCount: number;
    cancelledCount: number;
    noShowCount: number;
}

export interface SessionModeSplitSummary {
    physicalSessionCount: number;
    onlineSessionCount: number;
    physicalBookingCount: number;
    onlineBookingCount: number;
    physicalSessionPercentage: number;
    onlineSessionPercentage: number;
    physicalBookingPercentage: number;
    onlineBookingPercentage: number;
}

export interface NoShowRateSummary {
    totalEligibleAppointments: number;
    noShowCount: number;
    noShowRatePercentage: number;
}

export interface TopDoctorReportItem {
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    appointmentCount: number;
    completedCount: number;
    revenue: number;
}

export interface DoctorAverageRatingItem {
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    approvedReviewCount: number;
    averageRating: number;
}

export interface ManagerOperationalSummaryReportResponse {
    fromDate: string;
    toDate: string;
    appointmentsPerDay: DailyAppointmentSummaryItem[];
    modeSplit: SessionModeSplitSummary;
    noShowRate: NoShowRateSummary;
    topDoctors: TopDoctorReportItem[];
    doctorRatings: DoctorAverageRatingItem[];
}

export interface ManagerOperationalSummaryQuery {
    fromDate?: string;
    toDate?: string;
}

export function getOperationalSummaryReport(
    query: ManagerOperationalSummaryQuery = {},
): Promise<ManagerOperationalSummaryReportResponse> {
    const qs = buildQueryString({ ...query });
    return apiGet<ManagerOperationalSummaryReportResponse>(
        `/manager/reports/operational-summary${qs}`,
    );
}

// ============================================================================
// FR-018 / FR-14: Notices & Feedback Moderation
// ============================================================================

export interface ManagerNotice {
    id: number;
    createdBy: number | null;
    title: string;
    content: string;
    published: boolean;
    publishedAt: string | null;
    createdAt: string | null;
}

export interface ManagerNoticeRequest {
    title: string;
    content: string;
    published?: boolean | null;
}

export interface ManagerNoticePublishRequest {
    published: boolean;
}

export interface ManagerNoticesQuery {
    page?: number;
    size?: number;
    published?: boolean;
    search?: string;
}

export type ManagerFeedbackStatus = "pending" | "approved" | "hidden" | "rejected";

export interface ManagerFeedback {
    id: number;
    appointmentId: number;
    doctorId: number;
    doctorName: string;
    specialisationName: string;
    patientName: string | null;
    rating: number;
    comment: string | null;
    status: ManagerFeedbackStatus;
    createdAt: string;
}

export interface ManagerFeedbackQuery {
    page?: number;
    size?: number;
    status?: ManagerFeedbackStatus;
    doctorId?: number;
}

export function listNotices(
    query: ManagerNoticesQuery = {},
): Promise<PageResponse<ManagerNotice>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerNotice>>(`/manager/notices${qs}`);
}

export function createNotice(request: ManagerNoticeRequest): Promise<ManagerNotice> {
    return apiPost<ManagerNotice>("/manager/notices", request);
}

export function updateNotice(id: number, request: ManagerNoticeRequest): Promise<ManagerNotice> {
    return apiPut<ManagerNotice>(`/manager/notices/${id}`, request);
}

export function publishNotice(id: number, published: boolean): Promise<ManagerNotice> {
    const payload: ManagerNoticePublishRequest = { published };
    return apiPatch<ManagerNotice>(`/manager/notices/${id}/publish`, payload);
}

export function deleteNotice(id: number): Promise<void> {
    return apiDelete(`/manager/notices/${id}`);
}

export function listFeedback(
    query: ManagerFeedbackQuery = {},
): Promise<PageResponse<ManagerFeedback>> {
    const qs = buildQueryString({ ...query });
    return apiGet<PageResponse<ManagerFeedback>>(`/manager/feedback${qs}`);
}

export function approveFeedback(id: number): Promise<ManagerFeedback> {
    return apiPatch<ManagerFeedback>(`/manager/feedback/${id}/approve`);
}

export function hideFeedback(id: number): Promise<ManagerFeedback> {
    return apiPatch<ManagerFeedback>(`/manager/feedback/${id}/hide`);
}

export function deleteFeedback(id: number): Promise<void> {
    return apiDelete(`/manager/feedback/${id}`);
}
