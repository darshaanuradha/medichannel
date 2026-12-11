import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
    appointmentHistoryEndpoint,
    bookableSessionsEndpoint,
    cancelAppointment,
    createAppointment,
    doctorQueueEndpoint,
    fetchAppointmentHistory,
    fetchBookableSessions,
    fetchDoctorQueue,
    isBookableSession,
    isCustomerAppointment,
    isDoctorQueueItem,
    isPageResponse,
    updateDoctorAppointmentStatus,
    type BookableSession,
    type CustomerAppointment,
    type DoctorQueueItem,
    type PageResponse,
} from "@/lib/booking-contract";
import {
    CustomerAppointmentsView,
} from "@/components/appointments/CustomerAppointments";
import {
    allowedDoctorStatusActions,
    DoctorAppointmentsView,
} from "@/components/appointments/DoctorAppointments";

const session: BookableSession = {
    sessionId: 12,
    sessionDate: "2030-01-10",
    startTime: "09:00:00",
    endTime: "12:00:00",
    sessionType: "PHYSICAL",
    sessionStatus: "OPEN",
    maxPatients: 20,
    minutesPerPatient: 10,
    fee: 2500,
    delayMinutes: 0,
    availableAppointments: 7,
    doctorId: 4,
    doctorName: "Synthetic Doctor",
    specialisationName: "Cardiology",
    roomId: 3,
    roomNumber: "R-3",
    roomLocation: "Level 1",
    reason: "Chest checkup",
    nowServing: null,
    patientsAhead: null,
};

const appointment: CustomerAppointment = {
    appointmentId: 91,
    sessionId: 12,
    bookingReference: "synthetic-booking-reference",
    appointmentNumber: 8,
    status: "BOOKED",
    paymentStatus: "pending",
    bookedAt: "2030-01-01T04:00:00Z",
    estimatedTime: "2030-01-10T04:10:00Z",
    sessionDate: "2030-01-10",
    startTime: "09:00:00",
    endTime: "12:00:00",
    sessionType: "PHYSICAL",
    sessionStatus: "OPEN",
    fee: 2500,
    doctorId: 4,
    doctorName: "Synthetic Doctor",
    specialisationName: "Cardiology",
    roomId: 3,
    roomNumber: "R-3",
    roomLocation: "Level 1",
    reason: "Chest checkup",
    nowServing: null,
    patientsAhead: null,
};

const queueItem: DoctorQueueItem = {
    appointmentId: 91,
    sessionId: 12,
    patientId: 42,
    appointmentNumber: 8,
    status: "ARRIVED",
    sessionType: "PHYSICAL",
};

function page<T>(content: T[]): PageResponse<T> {
    return {
        content,
        page: 0,
        size: 20,
        totalElements: content.length,
        totalPages: content.length === 0 ? 0 : 1,
    };
}

function customerViewProps(
    overrides: Partial<Parameters<typeof CustomerAppointmentsView>[0]> = {},
): Parameters<typeof CustomerAppointmentsView>[0] {
    return {
        date: "",
        type: "",
        onDateChange: () => undefined,
        onTypeChange: () => undefined,
        sessions: null,
        sessionsLoading: false,
        sessionsError: "",
        sessionPage: 0,
        onRetrySessions: () => undefined,
        onPreviousSessionPage: () => undefined,
        onNextSessionPage: () => undefined,
        bookingConfirmationId: null,
        bookingInFlightId: null,
        bookingError: "",
        bookingSuccess: null,
        onRequestBooking: () => undefined,
        onCancelBooking: () => undefined,
        onConfirmBooking: () => undefined,
        history: null,
        historyLoading: false,
        historyError: "",
        historyPage: 0,
        cancellationConfirmationId: null,
        cancellationInFlightId: null,
        cancellationError: "",
        cancellationSuccess: "",
        onRetryHistory: () => undefined,
        onPreviousHistoryPage: () => undefined,
        onNextHistoryPage: () => undefined,
        onRequestCancellation: () => undefined,
        onCancelCancellation: () => undefined,
        onConfirmCancellation: () => undefined,
        ...overrides,
    };
}

function doctorViewProps(
    overrides: Partial<Parameters<typeof DoctorAppointmentsView>[0]> = {},
): Parameters<typeof DoctorAppointmentsView>[0] {
    return {
        sessionIdInput: "",
        selectedSessionId: null,
        sessionIdError: "",
        onSessionIdChange: () => undefined,
        onSelectSession: () => undefined,
        queue: null,
        loading: false,
        error: "",
        page: 0,
        updatingAppointmentId: null,
        successMessage: "",
        onRetry: () => undefined,
        onPrevious: () => undefined,
        onNext: () => undefined,
        onUpdateStatus: () => undefined,
        ...overrides,
    };
}

function jsonResponse(value: unknown, status = 200): Response {
    return new Response(JSON.stringify(value), {
        status,
        headers: { "content-type": "application/json" },
    });
}

function csrfResponse(): Response {
    return jsonResponse({ csrfToken: "A".repeat(43) });
}

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

describe("booking API contracts", () => {
    it("builds only approved session and pagination query parameters", () => {
        expect(bookableSessionsEndpoint(2, {
            date: "2030-01-10",
            type: "ONLINE",
        })).toBe("/sessions?page=2&size=20&date=2030-01-10&type=ONLINE");
        expect(appointmentHistoryEndpoint(1)).toBe("/appointments/me?page=1&size=20");
        expect(doctorQueueEndpoint(12, 0))
            .toBe("/doctor/sessions/12/appointments?page=0&size=20");
    });

    it("validates API response fields and pagination metadata", () => {
        expect(isBookableSession(session)).toBe(true);
        expect(isBookableSession({ ...session, sessionStatus: "CANCELLED" })).toBe(false);
        expect(isBookableSession({ ...session, availableAppointments: 21 })).toBe(false);
        expect(isCustomerAppointment(appointment)).toBe(true);
        expect(isCustomerAppointment({ ...appointment, status: "UNKNOWN" })).toBe(false);
        expect(isDoctorQueueItem(queueItem)).toBe(true);
        expect(isDoctorQueueItem({ ...queueItem, patientId: 0 })).toBe(false);
        expect(isPageResponse(page([session]), 0, 20, isBookableSession, (item) => item.sessionId)).toBe(true);
        expect(isPageResponse(page([session]), 1, 20, isBookableSession, (item) => item.sessionId)).toBe(false);
    });

    it("loads available sessions and customer history through the shared API helper", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(jsonResponse(page([session])))
            .mockResolvedValueOnce(jsonResponse(page([appointment])));
        vi.stubGlobal("fetch", fetchMock);

        await expect(fetchBookableSessions(0, { type: "PHYSICAL" }))
            .resolves.toMatchObject({ content: [session] });
        await expect(fetchAppointmentHistory(0))
            .resolves.toMatchObject({ content: [appointment] });

        expect(String(fetchMock.mock.calls[0][0]))
            .toBe("/api/v1/sessions?page=0&size=20&type=PHYSICAL");
        expect(String(fetchMock.mock.calls[1][0]))
            .toBe("/api/v1/appointments/me?page=0&size=20");
    });

    it("books using the selected session ID and reason for visit", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(jsonResponse(appointment, 201));
        vi.stubGlobal("fetch", fetchMock);

        await expect(createAppointment(session.sessionId, "Chest checkup")).resolves.toEqual(appointment);
        expect(String(fetchMock.mock.calls[1][0])).toBe("/api/v1/appointments");
        expect(fetchMock.mock.calls[1][1]?.body)
            .toBe(JSON.stringify({ sessionId: session.sessionId, reason: "Chest checkup" }));
    });

    it("cancels without a request body and updates doctor status using PATCH", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(new Response(null, { status: 204 }))
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(new Response(null, { status: 204 }));
        vi.stubGlobal("fetch", fetchMock);

        await expect(cancelAppointment(appointment.appointmentId)).resolves.toBeUndefined();
        await expect(updateDoctorAppointmentStatus(appointment.appointmentId, "IN_CONSULTATION"))
            .resolves.toBeUndefined();

        expect(String(fetchMock.mock.calls[1][0]))
            .toBe("/api/v1/appointments/91/cancel");
        expect(fetchMock.mock.calls[1][1]?.body).toBeUndefined();
        expect(String(fetchMock.mock.calls[3][0]))
            .toBe("/api/v1/doctor/appointments/91/status");
        expect(fetchMock.mock.calls[3][1]?.method).toBe("PATCH");
        expect(fetchMock.mock.calls[3][1]?.body)
            .toBe(JSON.stringify({ status: "IN_CONSULTATION" }));

        fetchMock.mockResolvedValueOnce(jsonResponse(page([queueItem])));
        await expect(fetchDoctorQueue(12, 0)).resolves.toMatchObject({ content: [queueItem] });
    });
});

describe("booking and queue views", () => {
    it("renders session details, booking confirmation, and profile-required errors", () => {
        const markup = renderToStaticMarkup(createElement(CustomerAppointmentsView, customerViewProps({
            sessions: page([session]),
            bookingConfirmationId: session.sessionId,
            bookingSuccess: appointment,
            history: page([appointment]),
            cancellationConfirmationId: appointment.appointmentId,
            bookingError: "Your account has no linked customer profile.",
        })));

        expect(markup).toContain("Synthetic Doctor");
        expect(markup).toContain("Cardiology");
        expect(markup).toContain("2030-01-10");
        expect(markup).toContain("LKR 2500.00");
        expect(markup).toContain("7 appointments available");
        expect(markup).toContain("synthetic-booking-reference");
        expect(markup).toContain("Appointment number: 8");
        expect(markup).toContain("Room: Room R-3 · Level 1");
        expect(markup).toContain("Payment");
        expect(markup).toContain("Estimated time (Asia/Colombo)");
        expect(markup).toContain("Reason for visit");
        expect(markup).toContain("Chest checkup");
        expect(markup).toContain("Confirm cancellation");
        expect(markup).toContain("at least three hours");
        expect(markup).toContain('role="alert"');
    });

    it("does not duplicate Dr. or Room prefixes when backend values already include them", () => {
        const prefixedSession: BookableSession = {
            ...session,
            doctorName: "Dr. Kavinda Perera",
            roomNumber: "Room 101",
        };
        const prefixedAppointment: CustomerAppointment = {
            ...appointment,
            doctorName: "Dr. Kavinda Perera",
            roomNumber: "Room 101",
        };
        const markup = renderToStaticMarkup(createElement(CustomerAppointmentsView, customerViewProps({
            sessions: page([prefixedSession]),
            bookingSuccess: prefixedAppointment,
            history: page([prefixedAppointment]),
        })));

        expect(markup).toContain("Dr. Kavinda Perera");
        expect(markup).not.toContain("Dr. Dr.");
        expect(markup).toContain("Room 101");
        expect(markup).not.toContain("Room Room");
    });

    it("renders live now serving, patients ahead, and completed actions", () => {
        const runningAppointment: CustomerAppointment = {
            ...appointment,
            sessionType: "ONLINE",
            sessionStatus: "IN_PROGRESS",
            status: "IN_CONSULTATION",
            nowServing: 5,
            patientsAhead: 2,
        };
        const completedAppointment: CustomerAppointment = {
            ...appointment,
            appointmentId: 92,
            sessionType: "ONLINE",
            sessionStatus: "COMPLETED",
            status: "COMPLETED",
        };
        const markup = renderToStaticMarkup(createElement(CustomerAppointmentsView, customerViewProps({
            history: page([runningAppointment, completedAppointment]),
        })));

        expect(markup).toContain("Now serving");
        expect(markup).toContain("#5");
        expect(markup).toContain("Patients ahead");
        expect(markup).toContain("Join consultation chat");
        expect(markup).toContain("Summary &amp; Print");
        expect(markup).toContain("Leave feedback");
    });

    it("shows loading, empty, and retryable API error states", () => {
        const loadingMarkup = renderToStaticMarkup(createElement(
            CustomerAppointmentsView,
            customerViewProps({ sessionsLoading: true, historyLoading: true }),
        ));
        expect(loadingMarkup).toContain("Loading available sessions...");
        expect(loadingMarkup).toContain("Loading your appointments...");

        const emptyMarkup = renderToStaticMarkup(createElement(
            CustomerAppointmentsView,
            customerViewProps({ sessions: page([]), history: page([]) }),
        ));
        expect(emptyMarkup).toContain("No bookable sessions match these filters.");
        expect(emptyMarkup).toContain("You do not have any appointments yet.");

        const errorMarkup = renderToStaticMarkup(createElement(
            CustomerAppointmentsView,
            customerViewProps({
                sessionsError: "The appointment service is unavailable.",
                historyError: "Your account has no linked customer profile.",
            }),
        ));
        expect(errorMarkup).toContain("Retry");
        expect(errorMarkup).toContain('role="alert"');
    });

    it("renders only patient ID and queue-operational fields for doctors", () => {
        const privateQueueItem = {
            ...queueItem,
            full_name_ciphertext: "synthetic-ciphertext",
        };
        const markup = renderToStaticMarkup(createElement(
            DoctorAppointmentsView,
            doctorViewProps({
                sessionIdInput: "12",
                selectedSessionId: 12,
                queue: page([privateQueueItem]),
            }),
        ));

        expect(markup).toContain("Patient ID: 42");
        expect(markup).toContain("PHYSICAL");
        expect(markup).toContain("Mark IN CONSULTATION");
        expect(markup).not.toContain("synthetic-ciphertext");
        expect(markup).not.toContain("full_name_ciphertext");
    });

    it("offers only transitions approved for each appointment type and status", () => {
        expect(allowedDoctorStatusActions({ status: "BOOKED", sessionType: "PHYSICAL" }))
            .toEqual(["NO_SHOW"]);
        expect(allowedDoctorStatusActions({ status: "ARRIVED", sessionType: "PHYSICAL" }))
            .toEqual(["IN_CONSULTATION", "NO_SHOW"]);
        expect(allowedDoctorStatusActions({ status: "BOOKED", sessionType: "ONLINE" }))
            .toEqual(["IN_CONSULTATION", "NO_SHOW"]);
        expect(allowedDoctorStatusActions({ status: "IN_CONSULTATION", sessionType: "ONLINE" }))
            .toEqual(["COMPLETED"]);
        expect(allowedDoctorStatusActions({ status: "COMPLETED", sessionType: "PHYSICAL" }))
            .toEqual([]);
    });
});
