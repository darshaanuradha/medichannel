"use client";

import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import { ApiError } from "@/lib/api";
import {
  fetchAppointmentFeedback,
  fetchConsultationSummary,
  submitAppointmentFeedback,
  type CustomerConsultationSummary,
  type CustomerFeedback,
} from "@/lib/booking-contract";
import { formatDoctorDisplayName, formatSessionTime } from "@/lib/public-discovery";

interface ConsultationSummaryViewProps {
  appointmentId: number;
}

export default function ConsultationSummaryView({ appointmentId }: ConsultationSummaryViewProps) {
  const [summary, setSummary] = useState<CustomerConsultationSummary | null>(null);
  const [feedback, setFeedback] = useState<CustomerFeedback | null>(null);
  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState("");
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [feedbackNotice, setFeedbackNotice] = useState("");

  useEffect(() => {
    let active = true;
    async function loadSummary() {
      try {
        const summaryData = await fetchConsultationSummary(appointmentId);
        if (!active) return;
        setSummary(summaryData);
        setError("");
        try {
          const feedbackData = await fetchAppointmentFeedback(appointmentId);
          if (!active) return;
          setFeedback(feedbackData);
        } catch (fbErr) {
          if (!active) return;
          if (fbErr instanceof ApiError && fbErr.status === 404) {
            setFeedback(null);
          } else {
            throw fbErr;
          }
        }
      } catch (err) {
        if (!active) return;
        setError(err instanceof Error ? err.message : "Unable to load consultation summary.");
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void loadSummary();
    return () => {
      active = false;
    };
  }, [appointmentId]);

  async function handleSubmitFeedback(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setError("");
    setFeedbackNotice("");
    try {
      const saved = await submitAppointmentFeedback(
        appointmentId,
        rating,
        comment.trim() || undefined,
      );
      setFeedback(saved);
      setFeedbackNotice("Thank you! Your feedback has been submitted.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to submit feedback.");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <>
      <section className="content-panel mc-print-summary">
        <div style={{ marginBottom: "14px", paddingBottom: "12px", borderBottom: "1px solid var(--border)" }}>
          <span style={{ fontSize: "11px", fontWeight: 700, letterSpacing: "0.1em", textTransform: "uppercase", color: "var(--accent)" }}>
            Lanka Care Hospital · MediChannel Consultation Summary
          </span>
        </div>
        <div className="booking-card-heading">
          <div>
            <h3>
              {summary
                ? `${formatDoctorDisplayName(summary.doctorName)} · ${summary.specialisationName}`
                : `Appointment #${appointmentId}`}
            </h3>
            {summary && (
              <p>
                Ref {summary.bookingReference} · {summary.sessionDate} (
                {formatSessionTime(summary.startTime)} – {formatSessionTime(summary.endTime)})
              </p>
            )}
          </div>
          <div className="booking-actions no-print">
            <button
              type="button"
              className="booking-button booking-button-primary"
              onClick={() => window.print()}
            >
              Print Summary
            </button>
            <Link href="/patient/appointments" className="booking-button">
              Back to Appointments
            </Link>
          </div>
        </div>

        {error && (
          <p className="booking-notice booking-notice-error no-print" role="alert" style={{ marginTop: "12px" }}>
            {error}
          </p>
        )}
        {loading && <p className="booking-empty no-print" style={{ marginTop: "12px" }}>Loading visit summary...</p>}

        {!loading && summary && (
          <dl className="booking-details" style={{ marginTop: "16px" }}>
            <div>
              <dt>Status</dt>
              <dd>{summary.appointmentStatus}</dd>
            </div>
            <div>
              <dt>Queue Number</dt>
              <dd>#{summary.appointmentNumber}</dd>
            </div>
            <div>
              <dt>Session Mode</dt>
              <dd>{summary.sessionType}</dd>
            </div>
            {summary.reason && (
              <div>
                <dt>Reason for Visit</dt>
                <dd>{summary.reason}</dd>
              </div>
            )}
            <div>
              <dt>Diagnosis</dt>
              <dd>{summary.diagnosis || "Not recorded yet"}</dd>
            </div>
            <div>
              <dt>Medical Advice</dt>
              <dd>{summary.advice || "Not recorded yet"}</dd>
            </div>
            <div>
              <dt>Prescription</dt>
              <dd>{summary.prescription || "No prescription issued"}</dd>
            </div>
          </dl>
        )}
      </section>

      {!loading && summary && summary.appointmentStatus === "COMPLETED" && (
        <section className="content-panel no-print">
          <h3>Doctor Feedback</h3>
          {feedbackNotice && (
            <p className="booking-notice booking-notice-success" style={{ marginBottom: "12px" }}>
              {feedbackNotice}
            </p>
          )}
          {feedback ? (
            <dl className="booking-details">
              <div>
                <dt>Rating</dt>
                <dd>{feedback.rating} / 5</dd>
              </div>
              <div>
                <dt>Comment</dt>
                <dd>{feedback.comment || "No comment provided"}</dd>
              </div>
              <div>
                <dt>Status</dt>
                <dd>{feedback.status}</dd>
              </div>
            </dl>
          ) : (
            <form onSubmit={(e) => void handleSubmitFeedback(e)} style={{ display: "grid", gap: "12px" }}>
              <label className="booking-field">
                <span>Rating (1 to 5)</span>
                <select
                  value={rating}
                  onChange={(e) => setRating(Number(e.target.value))}
                  disabled={submitting}
                >
                  {[5, 4, 3, 2, 1].map((value) => (
                    <option key={value} value={value}>
                      {value} Star{value === 1 ? "" : "s"}
                    </option>
                  ))}
                </select>
              </label>
              <label className="booking-field">
                <span>Comment (optional)</span>
                <input
                  type="text"
                  maxLength={1000}
                  value={comment}
                  onChange={(e) => setComment(e.target.value)}
                  placeholder="Share your experience with this consultation..."
                  disabled={submitting}
                />
              </label>
              <div>
                <button
                  type="submit"
                  className="booking-button booking-button-primary"
                  disabled={submitting}
                >
                  {submitting ? "Submitting..." : "Submit Feedback"}
                </button>
              </div>
            </form>
          )}
        </section>
      )}
    </>
  );
}
