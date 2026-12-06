"use client";

import { type FormEvent, useState } from "react";
import { apiPost } from "@/lib/api";
import {
  type CustomerFeedback,
  MAX_FEEDBACK_COMMENT_LENGTH,
  validateFeedbackInput,
} from "@/lib/consultation-summary";

interface VisitFeedbackSectionProps {
  appointmentId: number;
  initialFeedback: CustomerFeedback;
  onSubmitted: (feedback: CustomerFeedback) => void;
}

const RATING_OPTIONS = [1, 2, 3, 4, 5] as const;

export default function VisitFeedbackSection({
  appointmentId,
  initialFeedback,
  onSubmitted,
}: VisitFeedbackSectionProps) {
  const [feedback, setFeedback] = useState<CustomerFeedback>(initialFeedback);
  const [rating, setRating] = useState<number>(initialFeedback.rating ?? 0);
  const [comment, setComment] = useState<string>(initialFeedback.comment ?? "");
  const [fieldErrors, setFieldErrors] = useState<{ rating?: string; comment?: string }>({});
  const [submitError, setSubmitError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const errors = validateFeedbackInput(rating, comment);
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      setSubmitError("");
      return;
    }

    setSubmitting(true);
    setFieldErrors({});
    setSubmitError("");
    try {
      const trimmedComment = comment.trim();
      const created = await apiPost<CustomerFeedback>(
        `/appointments/me/${appointmentId}/feedback`,
        {
          rating,
          ...(trimmedComment ? { comment: trimmedComment } : {}),
        },
      );
      setFeedback(created);
      onSubmitted(created);
    } catch (requestError) {
      setSubmitError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to submit feedback right now.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="feedback-card no-print" aria-label="Doctor consultation feedback">
      <div className="feedback-card-header">
        <div>
          <h3>Consultation Feedback</h3>
          <p className="doctor-meta">
            Share your experience with <strong>{feedback.doctorName}</strong>. One feedback entry is
            permitted per completed appointment.
          </p>
        </div>
        {feedback.submitted && feedback.status && (
          <span className="payment-badge">Status: {feedback.status}</span>
        )}
      </div>

      {feedback.submitted ? (
        <div className="feedback-readonly" role="status">
          <p className="feedback-stars" aria-label={`Rated ${feedback.rating} out of 5`}>
            {"★".repeat(feedback.rating ?? 0)}
            {"☆".repeat(Math.max(0, 5 - (feedback.rating ?? 0)))}{" "}
            <strong>{feedback.rating} / 5</strong>
          </p>
          <p className="clinical-text">
            {feedback.comment || "No written comment provided."}
          </p>
          <p className="booking-status-note">
            Thank you for your feedback. Manager review determines when approved feedback is
            published publicly.
          </p>
        </div>
      ) : (
        <form className="feedback-form" onSubmit={handleSubmit} noValidate>
          <fieldset className="rating-fieldset">
            <legend>Overall Rating (1 to 5)</legend>
            <div className="rating-group" role="radiogroup" aria-label="Consultation rating">
              {RATING_OPTIONS.map((value) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={rating === value}
                  className={
                    rating === value ? "rating-option rating-option-active" : "rating-option"
                  }
                  disabled={submitting}
                  onClick={() => {
                    setRating(value);
                    setFieldErrors((current) => ({ ...current, rating: undefined }));
                  }}
                >
                  {value} ★
                </button>
              ))}
            </div>
            {fieldErrors.rating && (
              <p className="auth-error" role="alert">
                {fieldErrors.rating}
              </p>
            )}
          </fieldset>

          <div className="form-field">
            <label htmlFor="visit-feedback-comment">Optional Comment</label>
            <textarea
              id="visit-feedback-comment"
              rows={4}
              maxLength={MAX_FEEDBACK_COMMENT_LENGTH}
              value={comment}
              disabled={submitting}
              placeholder="Share optional feedback about your consultation experience (max 1000 characters)..."
              onChange={(event) => {
                setComment(event.target.value);
                if (fieldErrors.comment) {
                  setFieldErrors((current) => ({ ...current, comment: undefined }));
                }
              }}
            />
            <span className="session-status-text">
              {comment.trim().length} / {MAX_FEEDBACK_COMMENT_LENGTH} characters
            </span>
            {fieldErrors.comment && (
              <p className="auth-error" role="alert">
                {fieldErrors.comment}
              </p>
            )}
          </div>

          {submitError && (
            <p className="auth-error" role="alert">
              {submitError}
            </p>
          )}

          <div>
            <button type="submit" className="primary-button" disabled={submitting}>
              {submitting ? "Submitting Feedback..." : "Submit Feedback"}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
