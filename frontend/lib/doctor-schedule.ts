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
    roomNumber?: string | null;
    delayMinutes?: number;
}

export interface DoctorAppointment {
    id: number;
    appointmentNumber: number;
    bookingReference: string;
    patientName?: string | null;
    reason?: string | null;
    status: string;
    paymentStatus: string;
}

// Page sizes matching backend DoctorScheduleService limits.
export const DOCTOR_PAGE_SIZE = 50;
export const DOCTOR_APPOINTMENT_PAGE_SIZE = 60;

// Consultation notes for one appointment (DR-04). Text is decrypted by the backend for the treating doctor only.
export interface ConsultationNotes {
    startedAt: string | null;
    endedAt: string | null;
    diagnosis: string | null;
    advice: string | null;
    prescription: string | null;
}

export interface ChatMessage {
    id: number;
    sentAt: string;
    mine: boolean;
    message: string;
}

// One saved version of the notes. Append-only on the backend, newest first.
export interface ConsultationNoteRevision {
    id: number;
    editedAt: string;
    editedByMe: boolean;
    diagnosis: string | null;
    advice: string | null;
    prescription: string | null;
}
