"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import PrintableVisitSummary from "@/components/patient/PrintableVisitSummary";
import VisitFeedbackSection from "@/components/patient/VisitFeedbackSection";
import { apiGet } from "@/lib/api";
import type {
  CustomerConsultationSummary,
  CustomerFeedback,
} from "@/lib/consultation-summary";

interface ConsultationSummaryViewProps {
  appointmentId: number;
}

export default function ConsultationSummaryView({
  appointmentId,
}: ConsultationSummaryViewProps) {
  const [summary, setSummary] = useState<CustomerConsultationSummary | null>(null);
  const [feedback, setFeedback] = useState<CustomerFeedback | null>(null);
  const [summaryError, setSummaryError] = useState("");
  const [feedbackError, setFeedbackError] = useState("");
  const [loading, setLoading] = useState(true);
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;

    async function loadPostVisitRecord() {
      const [summaryResult, feedbackResult] = await Promise.allSettled([
        apiGet<CustomerConsultationSummary>(
          `/appointments/me/${appointmentId}/consultation/summary`,
        ),
        apiGet<CustomerFeedback>(`/appointments/me/${appointmentId}/feedback`),
      ]);

      if (cancelled) {
        return;
      }

      if (summaryResult.status === "fulfilled") {
        setSummary(summaryResult.value);
        setSummaryError("");
      } else {
        setSummary(null);
        setSummaryError(
          summaryResult.reason instanceof Error
            ? summaryResult.reason.message
            : "Unable to load consultation summary.",
        );
      }

      if (feedbackResult.status === "fulfilled") {
        setFeedback(feedbackResult.value);
        setFeedbackError("");
      } else {
        setFeedback(null);
        setFeedbackError(
          feedbackResult.reason instanceof Error
            ? feedbackResult.reason.message
            : "Unable to load feedback status.",
        );
      }

      setLoading(false);
    }

    void loadPostVisitRecord();
    return () => {
      cancelled = true;
    };
  }, [appointmentId, reloadNonce]);

  function handleRetry() {
    setLoading(true);
    setSummaryError("");
    setFeedbackError("");
    setReloadNonce((current) => current + 1);
  }

  if (loading) {
    return (
      <section className="consultation-card no-print" role="status">
        <p className="discovery-status">Loading your consultation summary and feedback...</p>
      </section>
    );
  }

  return (
    <div className="summary-page-stack">
      <div className="summary-top-actions no-print">
        <Link href="/patient/appointments" className="secondary-button">
          Back to Appointments
        </Link>
        {summary?.sessionType === "ONLINE" && (
          <Link
            href={`/patient/appointments/${appointmentId}/consultation`}
            className="secondary-button"
          >
            View Consultation Chat
          </Link>
        )}
      </div>

      {summary ? (
        <PrintableVisitSummary summary={summary} />
      ) : (
        <section className="consultation-card no-print" role="alert">
          <h3>Consultation Summary Unavailable</h3>
          <p className="auth-error">{summaryError}</p>
          <div>
            <button type="button" className="primary-button" onClick={handleRetry}>
              Retry
            </button>
          </div>
        </section>
      )}

      {feedback ? (
        <VisitFeedbackSection
          key={`${appointmentId}-${feedback.submitted ? "submitted" : "open"}`}
          appointmentId={appointmentId}
          initialFeedback={feedback}
          onSubmitted={(saved) => {
            setFeedback(saved);
            setSummary((current) =>
              current ? { ...current, hasFeedback: true } : current,
            );
          }}
        />
      ) : (
        feedbackError && (
          <section className="feedback-card no-print" role="alert">
            <p className="auth-error">{feedbackError}</p>
          </section>
        )
      )}
    </div>
  );
}
