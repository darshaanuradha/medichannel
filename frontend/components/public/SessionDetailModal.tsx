"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";
import type { PublicSessionDetail } from "@/lib/public-discovery";
import { applyAvailabilityUpdateToSessionDetail } from "@/lib/stomp-realtime-client";
import { useAvailabilityRealtime } from "@/lib/use-session-realtime";

interface SessionDetailModalProps {
  sessionId: number;
  onClose: () => void;
}

export default function SessionDetailModal({
  sessionId,
  onClose,
}: SessionDetailModalProps) {
  const [detail, setDetail] = useState<PublicSessionDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useAvailabilityRealtime({
    sessionId,
    onUpdate: (update) => {
      setDetail((current) => applyAvailabilityUpdateToSessionDetail(current, update));
    },
  });

  useEffect(() => {
    let cancelled = false;

    async function fetchDetail() {
      try {
        const data = await apiGet<PublicSessionDetail>(`/public/sessions/${sessionId}`);
        if (!cancelled) {
          setDetail(data);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load session details.",
          );
          setDetail(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void fetchDetail();
    return () => {
      cancelled = true;
    };
  }, [sessionId]);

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
      aria-labelledby="session-detail-title"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="modal-card">
        <div className="modal-header">
          <h3 id="session-detail-title">Session Details</h3>
          <button
            type="button"
            className="modal-close"
            onClick={onClose}
            aria-label="Close session details"
          >
            ✕
          </button>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading session details...
          </p>
        ) : error ? (
          <p className="auth-error" role="alert">
            {error}
          </p>
        ) : detail ? (
          <div className="session-detail-body">
            <div className="session-detail-heading">
              <h4>{detail.doctorName}</h4>
              <span className="spec-badge">{detail.specialisationName}</span>
            </div>
            {detail.qualifications && (
              <p className="doctor-meta">{detail.qualifications}</p>
            )}
            <p className="doctor-meta">SLMC: {detail.slmcNumber}</p>

            <dl className="detail-grid">
              <div>
                <dt>Date</dt>
                <dd>{detail.sessionDate}</dd>
              </div>
              <div>
                <dt>Time</dt>
                <dd>
                  {formatSessionTime(detail.startTime)} – {formatSessionTime(detail.endTime)}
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
                <dt>Consultation Fee</dt>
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
              <div>
                <dt>Status</dt>
                <dd>{detail.status}</dd>
              </div>
              <div>
                <dt>Numbers Remaining</dt>
                <dd>
                  <strong>{detail.numbersRemaining}</strong> of {detail.maxPatients}
                </dd>
              </div>
              <div>
                <dt>Slot Duration</dt>
                <dd>{detail.minutesPerPatient} min / patient</dd>
              </div>
            </dl>

            <p className="booking-status-note">
              {detail.bookingOpen
                ? "Booking is currently open for this session."
                : detail.numbersRemaining === 0
                  ? "This session is currently full."
                  : "Booking window for this session is closed."}
            </p>

            <div className="modal-actions">
              {detail.bookingOpen && (
                <Link
                  href={`/patient/appointments?sessionId=${detail.id}`}
                  className="primary-button"
                >
                  Book This Session
                </Link>
              )}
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
