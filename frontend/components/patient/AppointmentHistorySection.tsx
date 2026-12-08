"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import AppointmentDetailModal from "@/components/patient/AppointmentDetailModal";
import CancelAppointmentDialog from "@/components/patient/CancelAppointmentDialog";
import { apiGet } from "@/lib/api";
import type {
  AppointmentCancellationResponse,
  CustomerAppointmentPage,
  CustomerAppointmentSummary,
} from "@/lib/customer-appointments";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";
import { applyQueueUpdateToAppointments } from "@/lib/stomp-realtime-client";
import { useSessionQueueRealtime } from "@/lib/use-session-realtime";

interface AppointmentHistorySectionProps {
  refreshTrigger?: number;
  onStartBooking?: () => void;
}

export default function AppointmentHistorySection({
  refreshTrigger = 0,
  onStartBooking,
}: AppointmentHistorySectionProps) {
  const [view, setView] = useState<"upcoming" | "past">("upcoming");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<CustomerAppointmentPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [manualRefresh, setManualRefresh] = useState(0);
  const [selectedAppointmentId, setSelectedAppointmentId] = useState<number | null>(null);
  const [cancellingAppointment, setCancellingAppointment] =
    useState<CustomerAppointmentSummary | null>(null);
  const [cancelBanner, setCancelBanner] = useState("");

  useEffect(() => {
    let cancelled = false;
    async function loadAppointments() {
      try {
        const result = await apiGet<CustomerAppointmentPage>(
          `/appointments/me?view=${view}&page=${page}&size=10`,
        );
        if (!cancelled) {
          setData(result);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load your appointments.",
          );
          setData(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }
    void loadAppointments();
    return () => {
      cancelled = true;
    };
  }, [view, page, refreshTrigger, manualRefresh]);

  const activeSessionIds =
    view === "upcoming" && data
      ? data.items
          .filter(
            (item) =>
              item.status === "BOOKED"
              || item.status === "ARRIVED"
              || item.status === "IN_CONSULTATION",
          )
          .map((item) => item.sessionId)
      : [];

  const { status: queueStatus } = useSessionQueueRealtime({
    sessionIds: activeSessionIds,
    onUpdate: (update) => {
      setData((current) =>
        current
          ? {
              ...current,
              items: applyQueueUpdateToAppointments(current.items, update),
            }
          : current,
      );
    },
    onReconnect: () => {
      setManualRefresh((current) => current + 1);
    },
  });

  const hasRunningSession = Boolean(
    view === "upcoming"
      && data?.items.some((item) => item.sessionStatus === "IN_PROGRESS"),
  );

  useEffect(() => {
    if (!hasRunningSession) {
      return;
    }
    const timer = window.setInterval(() => {
      setManualRefresh((current) => current + 1);
    }, 15_000);
    return () => window.clearInterval(timer);
  }, [hasRunningSession]);

  function handleViewChange(nextView: "upcoming" | "past") {
    if (nextView === view) {
      return;
    }
    setLoading(true);
    setError("");
    setPage(0);
    setView(nextView);
  }

  function handleRefresh() {
    setLoading(true);
    setError("");
    setManualRefresh((current) => current + 1);
  }

  function handlePageChange(nextPage: number) {
    setLoading(true);
    setError("");
    setPage(nextPage);
  }

  function handleCancelled(result: AppointmentCancellationResponse) {
    setCancellingAppointment(null);
    setCancelBanner(
      `Appointment #${result.appointmentNumber} (${result.bookingReference}) has been cancelled and retained in your Past history.`,
    );
    setLoading(true);
    setError("");
    setManualRefresh((current) => current + 1);
  }

  return (
    <section className="appointments-history-card" aria-label="My appointments and live queue">
      <div className="appointments-toolbar">
        <div className="segmented-tabs" role="tablist" aria-label="Appointment history view">
          <button
            type="button"
            role="tab"
            aria-selected={view === "upcoming"}
            className={view === "upcoming" ? "tab-button tab-button-active" : "tab-button"}
            onClick={() => handleViewChange("upcoming")}
          >
            Upcoming {data ? `(${data.upcomingCount})` : ""}
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={view === "past"}
            className={view === "past" ? "tab-button tab-button-active" : "tab-button"}
            onClick={() => handleViewChange("past")}
          >
            Past {data ? `(${Math.max(0, data.totalAppointmentsCount - data.upcomingCount)})` : ""}
          </button>
        </div>

        <div className="discovery-filter-actions">
          {activeSessionIds.length > 0 && (
            <span
              className={
                queueStatus === "connected"
                  ? "realtime-pill realtime-connected"
                  : "realtime-pill realtime-reconnecting"
              }
              role="status"
            >
              {queueStatus === "connected"
                ? "Live Queue · Connected"
                : queueStatus === "reconnecting"
                  ? "Live Queue · Reconnecting..."
                  : "Live Queue · Connecting..."}
            </span>
          )}
          <button type="button" className="secondary-button" onClick={handleRefresh}>
            Refresh Queue
          </button>
          {onStartBooking && (
            <button type="button" className="primary-button" onClick={onStartBooking}>
              Book Appointment
            </button>
          )}
        </div>
      </div>

      {cancelBanner && (
        <p className="auth-success" role="status">
          {cancelBanner}
        </p>
      )}

      {loading ? (
        <p className="discovery-status" role="status">
          Loading your {view} appointments...
        </p>
      ) : error ? (
        <div className="profile-state" role="alert">
          <p className="auth-error">{error}</p>
          <button type="button" className="primary-button" onClick={handleRefresh}>
            Try Again
          </button>
        </div>
      ) : data && data.items.length > 0 ? (
        <>
          <div className="appointment-card-list">
            {data.items.map((appointment) => (
              <AppointmentCard
                key={appointment.appointmentId}
                appointment={appointment}
                onSelect={() => setSelectedAppointmentId(appointment.appointmentId)}
                onRequestCancel={() => {
                  setCancelBanner("");
                  setCancellingAppointment(appointment);
                }}
              />
            ))}
          </div>

          {data.totalPages > 1 && (
            <nav className="discovery-pagination" aria-label="Appointment history pages">
              <button
                type="button"
                className="secondary-button"
                disabled={!data.hasPrevious}
                onClick={() => handlePageChange(data.page - 1)}
              >
                Previous
              </button>
              <span className="pagination-label">
                Page {data.page + 1} of {data.totalPages}
              </span>
              <button
                type="button"
                className="secondary-button"
                disabled={!data.hasNext}
                onClick={() => handlePageChange(data.page + 1)}
              >
                Next
              </button>
            </nav>
          )}
        </>
      ) : (
        <div className="discovery-state-card" role="status">
          <h3>No {view} appointments yet</h3>
          <p className="discovery-status">
            {view === "upcoming"
              ? "You do not have any upcoming appointments scheduled."
              : "Completed, cancelled, or past appointments will appear here."}
          </p>
          {view === "upcoming" && onStartBooking && (
            <button type="button" className="primary-button" onClick={onStartBooking}>
              Book Your First Appointment
            </button>
          )}
        </div>
      )}

      {selectedAppointmentId !== null && (
        <AppointmentDetailModal
          key={selectedAppointmentId}
          appointmentId={selectedAppointmentId}
          onClose={() => setSelectedAppointmentId(null)}
        />
      )}

      {cancellingAppointment !== null && (
        <CancelAppointmentDialog
          key={cancellingAppointment.appointmentId}
          appointment={cancellingAppointment}
          onCancelled={handleCancelled}
          onClose={() => setCancellingAppointment(null)}
        />
      )}
    </section>
  );
}

function AppointmentCard({
  appointment,
  onSelect,
  onRequestCancel,
}: {
  appointment: CustomerAppointmentSummary;
  onSelect: () => void;
  onRequestCancel: () => void;
}) {
  const canAttemptCancel =
    appointment.status === "BOOKED"
    && appointment.paymentStatus === "PENDING"
    && (appointment.sessionStatus === "SCHEDULED" || appointment.sessionStatus === "OPEN");
  const isOnlineConsultation =
    appointment.sessionType === "ONLINE"
    && appointment.status !== "CANCELLED"
    && appointment.status !== "NO_SHOW";
  return (
    <article className="appointment-card">
      <div className="appointment-card-header">
        <div>
          <div className="appointment-title-row">
            <span className="appointment-number-pill">#{appointment.appointmentNumber}</span>
            <h4>{appointment.doctorName}</h4>
            <span className="spec-badge">{appointment.specialisationName}</span>
          </div>
          <p className="doctor-meta">
            Ref: <strong>{appointment.bookingReference}</strong> · {appointment.sessionDate} ·{" "}
            {formatSessionTime(appointment.startTime)} – {formatSessionTime(appointment.endTime)}
          </p>
        </div>

        <div className="appointment-badges">
          <span className={`status-badge status-${appointment.status.toLowerCase()}`}>
            {appointment.status.replace("_", " ")}
          </span>
          <span className="payment-badge">Payment: {appointment.paymentStatus}</span>
        </div>
      </div>

      {appointment.sessionStatus === "IN_PROGRESS" && appointment.nowServingNumber !== undefined && (
        <div className="queue-strip" role="status">
          <span>
            Live Queue: <strong>Now Serving #{appointment.nowServingNumber}</strong>
          </span>
          {appointment.patientsAhead !== undefined && (
            <span>
              {appointment.status === "IN_CONSULTATION"
                ? "You are currently in consultation"
                : appointment.patientsAhead === 0
                  ? "You are next!"
                  : `${appointment.patientsAhead} patient${appointment.patientsAhead === 1 ? "" : "s"} ahead of you`}
            </span>
          )}
        </div>
      )}

      <div className="session-item-meta">
        <span
          className={
            appointment.sessionType === "ONLINE"
              ? "type-badge type-online"
              : "type-badge type-physical"
          }
        >
          {appointment.sessionType}
        </span>
        {appointment.sessionType === "PHYSICAL" && appointment.roomNumber && (
          <span>
            Room {appointment.roomNumber}
            {appointment.roomLocation ? ` (${appointment.roomLocation})` : ""}
          </span>
        )}
        <span>
          Est. Time: <strong>{formatSessionTime(appointment.estimatedTime)}</strong>
          {appointment.delayMinutes > 0 ? ` (+${appointment.delayMinutes}m delay)` : ""}
        </span>
        <span>{formatFeeLkr(appointment.fee)}</span>
        {appointment.sessionStatus !== "IN_PROGRESS" && appointment.patientsAhead !== undefined && (
          <span>
            {appointment.patientsAhead} patient{appointment.patientsAhead === 1 ? "" : "s"} ahead
          </span>
        )}
      </div>

      <div className="session-item-footer">
        <span className="session-status-text">Session: {appointment.sessionStatus}</span>
        <div className="appointment-card-actions">
          {appointment.status === "COMPLETED" && (
            <Link
              href={`/patient/appointments/${appointment.appointmentId}/summary`}
              className="link-button"
            >
              Summary &amp; Feedback
            </Link>
          )}
          {isOnlineConsultation && (
            <Link
              href={`/patient/appointments/${appointment.appointmentId}/consultation`}
              className="link-button"
            >
              {appointment.status === "COMPLETED" ? "View Consultation Chat" : "Join Consultation"}
            </Link>
          )}
          {canAttemptCancel && (
            <button
              type="button"
              className="danger-link-button"
              onClick={onRequestCancel}
            >
              Cancel Appointment
            </button>
          )}
          <button type="button" className="link-button" onClick={onSelect}>
            View Details
          </button>
        </div>
      </div>
    </article>
  );
}
