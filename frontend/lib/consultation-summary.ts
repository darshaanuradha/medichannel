export const MIN_FEEDBACK_RATING = 1;
export const MAX_FEEDBACK_RATING = 5;
export const MAX_FEEDBACK_COMMENT_LENGTH = 1000;

export interface CustomerConsultationSummary {
  appointmentId: number;
  bookingReference: string;
  appointmentNumber: number;
  patientFullName?: string;
  doctorName: string;
  doctorSlmcNumber: string;
  specialisationName: string;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "ONLINE" | "PHYSICAL";
  appointmentStatus: string;
  startedAt?: string;
  endedAt?: string;
  diagnosis?: string;
  advice?: string;
  prescription?: string;
  hasFeedback: boolean;
}

export interface CustomerFeedback {
  appointmentId: number;
  doctorName: string;
  submitted: boolean;
  feedbackId?: number;
  rating?: number;
  comment?: string;
  status?: "PENDING" | "APPROVED" | "REJECTED" | "HIDDEN";
  createdAt?: string;
}

export interface FeedbackInputPayload {
  rating: number;
  comment?: string;
}

export interface FeedbackValidationErrors {
  rating?: string;
  comment?: string;
}

export function validateFeedbackInput(
  rating: unknown,
  comment?: unknown,
): FeedbackValidationErrors {
  const errors: FeedbackValidationErrors = {};

  if (
    typeof rating !== "number"
    || !Number.isInteger(rating)
    || rating < MIN_FEEDBACK_RATING
    || rating > MAX_FEEDBACK_RATING
  ) {
    errors.rating = "Rating must be between 1 and 5";
  }

  if (comment !== undefined && comment !== null) {
    if (typeof comment !== "string") {
      errors.comment = "Comment must be plain text";
    } else if (comment.trim().length > MAX_FEEDBACK_COMMENT_LENGTH) {
      errors.comment = `Comment must be at most ${MAX_FEEDBACK_COMMENT_LENGTH} characters`;
    }
  }

  return errors;
}

export function extractFeedbackPayload(
  value: unknown,
): { payload: FeedbackInputPayload | null; fieldErrors: FeedbackValidationErrors } {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return {
      payload: null,
      fieldErrors: { rating: "Rating must be between 1 and 5" },
    };
  }

  const record = value as Record<string, unknown>;
  const fieldErrors = validateFeedbackInput(record.rating, record.comment);
  if (Object.keys(fieldErrors).length > 0) {
    return { payload: null, fieldErrors };
  }

  const trimmedComment =
    typeof record.comment === "string" ? record.comment.trim() : "";

  return {
    payload: {
      rating: record.rating as number,
      ...(trimmedComment ? { comment: trimmedComment } : {}),
    },
    fieldErrors: {},
  };
}
