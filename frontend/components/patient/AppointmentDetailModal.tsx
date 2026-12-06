"use client";

import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import type { CustomerAppointmentDetail } from "@/lib/customer-appointments";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";

interface AppointmentDetailModalProps {
  appointmentId: number;
  onClose: () => void;
}

export default function AppointmentDetailModal({
  appointmentId,
  onClose,
}: AppointmentDetailModalProps) {
  const [detail, setDetail] = useState<CustomerAppointmentDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    async function loadDetail() {
      try {
        const data = await apiGet<CustomerAppointmentDetail>(
          `/appointments/me/${appointmentId}`,
        );
        if (!cancelled) {
          setDetail(data);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load appointment details.",
          );
          setDetail(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }
    void loadDetail();
    return () => {
      cancelled = true;
    };
  }, [appointmentId]);

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose]);

  return (
    <div
      className="modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="appointment-detail-title"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="modal-card modal-card-wide">
        <div className="modal-header">
          <h3 id="appointment-detail-title">Appointment Details</h3>
          <button
            type="button"
            className="modal-close"
            onClick={onClose}
            aria-label="Close appointment details"
          >
            ✕
          </button>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading appointment details...
          </p>
        ) : error ? (
          <p className="auth-error" role="alert">
            {error}
          </p>
        ) : detail ? (
          <div className="session-detail-body">
            <div className="session-detail-heading">
              <div>
                <h4>
                  #{detail.appointmentNumber} — {detail.doctorName}
                </h4>
                <p className="doctor-meta">
                  {detail.qualifications || "Consultant"} · SLMC {detail.slmcNumber}
                </p>
              </div>
              <span className="spec-badge">{detail.specialisationName}</span>
            </div>

            {detail.sessionStatus === "IN_PROGRESS" && detail.nowServingNumber !== undefined && (
              <div className="queue-strip" role="status">
                <span>
                  Live Queue: <strong>Now Serving #{detail.nowServingNumber}</strong>
                </span>
                {detail.patientsAhead !== undefined && (
                  <span>
                    {detail.status === "IN_CONSULTATION"
                      ? "In consultation now"
                      : detail.patientsAhead === 0
                        ? "You are next in line"
                        : `${detail.patientsAhead} patient${detail.patientsAhead === 1 ? "" : "s"} ahead`}
                  </span>
                )}
              </div>
            )}

            <dl className="detail-grid">
              <div>
                <dt>Booking Reference</dt>
                <dd>
                  <strong>{detail.bookingReference}</strong>
                </dd>
              </div>
              <div>
                <dt>Appointment Status</dt>
                <dd>{detail.status}</dd>
              </div>
              <div>
                <dt>Payment Status</dt>
                <dd>{detail.paymentStatus}</dd>
              </div>
              <div>
                <dt>Session Status</dt>
                <dd>{detail.sessionStatus}</dd>
              </div>
              <div>
                <dt>Date &amp; Time</dt>
                <dd>
                  {detail.sessionDate} · {formatSessionTime(detail.startTime)} –{" "}
                  {formatSessionTime(detail.endTime)}
                </dd>
              </div>
              <div>
                <dt>Estimated Time (Asia/Colombo)</dt>
                <dd>
                  <strong>{formatSessionTime(detail.estimatedTime)}</strong>
                  {detail.delayMinutes > 0 ? ` (+${detail.delayMinutes}m delay)` : ""}
                </dd>
              </div>
              <div>
                <dt>Session Type</dt>
                <dd>
                  <span
                    className={
                      detail.sessionType === "ONLINE"
                        ? "type-badge type-online"
                        : "type-badge type-physical"
                    }
                  >
                    {detail.sessionType}
                  </span>
                </dd>
              </div>
              <div>
                <dt>Fee</dt>
                <dd>{formatFeeLkr(detail.fee)}</dd>
              </div>
              {detail.sessionType === "PHYSICAL" && detail.roomNumber && (
                <div>
                  <dt>Room</dt>
                  <dd>
                    {detail.roomNumber}
                    {detail.roomLocation ? ` (${detail.roomLocation})` : ""}
                  </dd>
                </div>
              )}
              {detail.patientsAhead !== undefined && detail.sessionStatus !== "IN_PROGRESS" && (
                <div>
                  <dt>Patients Ahead</dt>
                  <dd>{detail.patientsAhead}</dd>
                </div>
              )}
            </dl>

            <div className="reason-box">
              <strong>Reason for Visit</strong>
              <p>{detail.reason || "No reason recorded."}</p>
            </div>

            {detail.cancelledAt && (
              <p className="doctor-meta">Cancelled at: {detail.cancelledAt}</p>
            )}

            <div className="modal-actions">
              <button type="button" className="secondary-button" onClick={onClose}>
                Close
              </button>
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
}
