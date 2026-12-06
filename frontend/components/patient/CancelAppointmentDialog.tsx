"use client";

import { useEffect, useState } from "react";
import { apiPost } from "@/lib/api";
import type {
  AppointmentCancellationResponse,
  CustomerAppointmentSummary,
} from "@/lib/customer-appointments";
import { formatSessionTime } from "@/lib/public-discovery";

interface CancelAppointmentDialogProps {
  appointment: CustomerAppointmentSummary;
  onCancelled: (result: AppointmentCancellationResponse) => void;
  onClose: () => void;
}

export default function CancelAppointmentDialog({
  appointment,
  onCancelled,
  onClose,
}: CancelAppointmentDialogProps) {
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape" && !submitting) {
        onClose();
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose, submitting]);

  async function handleConfirm() {
    setError("");
    setSubmitting(true);
    try {
      const result = await apiPost<AppointmentCancellationResponse>(
        `/appointments/me/${appointment.appointmentId}/cancel`,
      );
      onCancelled(result);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to cancel this appointment. Please try again.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      className="modal-backdrop"
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="cancel-dialog-title"
      aria-describedby="cancel-dialog-description"
      onClick={(event) => {
        if (event.target === event.currentTarget && !submitting) {
          onClose();
        }
      }}
    >
      <div className="modal-card">
        <div className="modal-header">
          <h3 id="cancel-dialog-title">Cancel Appointment?</h3>
          <button
            type="button"
            className="modal-close"
            onClick={onClose}
            disabled={submitting}
            aria-label="Close cancellation dialog"
          >
            ✕
          </button>
        </div>

        <div className="session-detail-body">
          <p id="cancel-dialog-description" className="doctor-bio">
            Are you sure you want to cancel appointment{" "}
            <strong>#{appointment.appointmentNumber}</strong> ({appointment.bookingReference}) with{" "}
            <strong>{appointment.doctorName}</strong> on{" "}
            <strong>{appointment.sessionDate}</strong> at{" "}
            <strong>{formatSessionTime(appointment.startTime)}</strong>?
          </p>

          <p className="discovery-status">
            Per hospital policy (BR-07), only unpaid appointments can be cancelled until 3 hours
            before the session start time. Cancelled appointments remain visible in your Past
            History and the appointment number is never reused.
          </p>

          {error && (
            <p className="auth-error" role="alert">
              {error}
            </p>
          )}

          <div className="modal-actions">
            <button
              type="button"
              className="secondary-button"
              disabled={submitting}
              onClick={onClose}
            >
              Keep Appointment
            </button>
            <button
              type="button"
              className="danger-button"
              disabled={submitting}
              onClick={() => void handleConfirm()}
            >
              {submitting ? "Cancelling..." : "Confirm Cancellation"}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
