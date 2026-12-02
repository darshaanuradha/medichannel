// Types for the doctor schedule API (GET /api/v1/doctor/...).
// Patient identity is intentionally absent: the API does not return it.

export interface PageResponse<T> {
    content: T[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
}

export interface DoctorSession {
    id: number;
    sessionDate: string;
    startTime: string;
    sessionType: string;
    maxPatients: number;
    currentAppointmentNumber: number;
    status: string;
}

export interface DoctorAppointment {
    id: number;
    appointmentNumber: number;
    bookingReference: string;
    status: string;
    paymentStatus: string;
}

// The page size the UI requests implicitly (backend default and maximum).
export const DOCTOR_PAGE_SIZE = 50;
