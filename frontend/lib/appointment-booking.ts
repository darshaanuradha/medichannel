export interface AppointmentBookingPayload {
  sessionId: number;
  reason: string;
}

export interface AppointmentBookingResponse {
  appointmentId: number;
  bookingReference: string;
  sessionId: number;
  doctorId: number;
  doctorName: string;
  specialisationName: string;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "PHYSICAL" | "ONLINE";
  roomNumber?: string;
  roomLocation?: string;
  appointmentNumber: number;
  estimatedTime: string;
  estimatedDateTime: string;
  fee: number;
  status: string;
  paymentStatus: string;
  bookedAt: string;
}

export const BOOKING_FIELD_NAMES = ["sessionId", "reason"] as const;

export type BookingFieldName = (typeof BOOKING_FIELD_NAMES)[number];

export type BookingFieldErrors = Partial<Record<BookingFieldName, string>>;

export function validateBookingFields(
  sessionId: number | null,
  reason: string,
): BookingFieldErrors {
  const errors: BookingFieldErrors = {};

  if (
    sessionId === null
    || !Number.isSafeInteger(sessionId)
    || sessionId <= 0
  ) {
    errors.sessionId = "Please select an available session";
  }

  const trimmedReason = reason.trim();
  if (!trimmedReason) {
    errors.reason = "Reason for visit is required";
  } else if (trimmedReason.length < 3 || trimmedReason.length > 500) {
    errors.reason = "Reason for visit must be between 3 and 500 characters";
  }

  return errors;
}

export function extractBookingPayload(
  value: unknown,
): AppointmentBookingPayload | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }

  const record = value as Record<string, unknown>;
  const rawSessionId = record.sessionId;
  const rawReason = record.reason;

  let sessionId: number;
  if (typeof rawSessionId === "number" && Number.isSafeInteger(rawSessionId) && rawSessionId > 0) {
    sessionId = rawSessionId;
  } else if (typeof rawSessionId === "string" && /^[1-9]\d{0,15}$/.test(rawSessionId.trim())) {
    sessionId = Number(rawSessionId.trim());
  } else {
    return null;
  }

  if (typeof rawReason !== "string") {
    return null;
  }

  return {
    sessionId,
    reason: rawReason.trim(),
  };
}

export function sanitizeBookingFieldErrors(
  value: unknown,
): BookingFieldErrors | undefined {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return undefined;
  }

  const record = value as Record<string, unknown>;
  const sanitized: BookingFieldErrors = {};
  let hasEntries = false;

  for (const field of BOOKING_FIELD_NAMES) {
    const candidate = record[field];
    if (typeof candidate === "string" && candidate.trim().length > 0) {
      sanitized[field] = candidate.trim();
      hasEntries = true;
    }
  }

  return hasEntries ? sanitized : undefined;
}

export function isBookingResponse(value: unknown): value is AppointmentBookingResponse {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  const record = value as Record<string, unknown>;
  return typeof record.appointmentId === "number"
    && typeof record.bookingReference === "string"
    && typeof record.sessionId === "number"
    && typeof record.appointmentNumber === "number"
    && typeof record.estimatedTime === "string"
    && typeof record.status === "string"
    && typeof record.paymentStatus === "string";
}
