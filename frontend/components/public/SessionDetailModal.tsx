"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import AppIcon from "@/components/common/AppIcon";
import { apiGet } from "@/lib/api";
import type { CurrentUser } from "@/lib/auth-contract";
import { subscribePublicSessionAvailability } from "@/lib/realtime-client";
import {
  formatDoctorDisplayName,
  formatFeeLkr,
  formatFriendlySessionDate,
  formatRoomLabel,
  formatSessionTime,
  getColomboIsoDate,
  getDoctorInitials,
} from "@/lib/public-discovery";
import type { PublicSessionDetail } from "@/lib/public-discovery";

interface SessionDetailModalProps {
  sessionId: number;
  onClose: () => void;
}

function formatCutoffColombo(isoString: string): string {
  const parsed = new Date(isoString);
  if (Number.isNaN(parsed.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat("en-LK", {
    timeZone: "Asia/Colombo",
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(parsed);
}

export default function SessionDetailModal({
  sessionId,
  onClose,
}: SessionDetailModalProps) {
  const [detail, setDetail] = useState<PublicSessionDetail | null>(null);
  const [signedInUser, setSignedInUser] = useState<CurrentUser | null>(null);
  const [todayColombo, setTodayColombo] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    apiGet<CurrentUser>("/auth/me")
      .then((user) => {
        if (active) setSignedInUser(user);
      })
      .catch(() => {
        if (active) setSignedInUser(null);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;

    async function fetchDetail() {
      try {
        const data = await apiGet<PublicSessionDetail>(`/public/sessions/${sessionId}`);
        if (!cancelled) {
          setTodayColombo(getColomboIsoDate(0));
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
    const unsubscribeAvailability = subscribePublicSessionAvailability(sessionId, (payload) => {
      if (cancelled) return;
      setDetail((prev) => {
        if (!prev || prev.id !== payload.sessionId) return prev;
        return {
          ...prev,
          status: payload.sessionStatus,
          maxPatients: payload.maxPatients,
          numbersRemaining: payload.remainingSlots,
          bookingOpen:
            payload.remainingSlots > 0
            && (payload.sessionStatus === "OPEN" || payload.sessionStatus === "SCHEDULED")
            && prev.bookingOpen,
        };
      });
    });
    return () => {
      cancelled = true;
      unsubscribeAvailability();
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

  const dateInfo = detail ? formatFriendlySessionDate(detail.sessionDate, todayColombo) : null;
  const capacityPct =
    detail && detail.maxPatients > 0
      ? Math.max(0, Math.min(100, Math.round((detail.numbersRemaining / detail.maxPatients) * 100)))
      : 0;
  const capacityTone =
    detail && detail.numbersRemaining === 0
      ? "full"
      : detail && detail.numbersRemaining <= 3
        ? "low"
        : "open";
  const cutoffLabel = detail?.bookingClosesAt ? formatCutoffColombo(detail.bookingClosesAt) : "";

  return (
    <div
      className="modal-backdrop modal-backdrop-animated"
      role="dialog"
      aria-modal="true"
      aria-labelledby="session-detail-title"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="modal-card modal-card-animated">
        <div className="modal-header">
          <div>
            <span className="modal-eyebrow">CHANNELLING SESSION</span>
            <h3 id="session-detail-title">Session Details &amp; Availability</h3>
          </div>
          <button
            type="button"
            className="modal-close"
            onClick={onClose}
            aria-label="Close session details"
          >
            <AppIcon name="close" size={16} />
          </button>
        </div>

        {loading ? (
          <div className="modal-skeleton" role="status" aria-label="Loading session details">
            <div className="skeleton-line skeleton-w-60" />
            <div className="skeleton-line skeleton-w-40" />
            <div className="skeleton-box" />
          </div>
        ) : error ? (
          <div className="modal-error-box" role="alert">
            <p className="auth-error">{error}</p>
            <button type="button" className="secondary-button" onClick={onClose}>
              Close
            </button>
          </div>
        ) : detail ? (
          <div className="session-detail-body">
            <div className="modal-doctor-banner">
              <div className="mc-monogram" aria-hidden="true">
                {getDoctorInitials(detail.doctorName)}
              </div>
              <div className="modal-doctor-info">
                <div className="session-detail-heading">
                  <h4>{formatDoctorDisplayName(detail.doctorName)}</h4>
                  <span className="mc-doctor-specialty">{detail.specialisationName}</span>
                </div>
                <p className="doctor-meta">
                  {detail.qualifications || "Consultant Specialist"} · SLMC {detail.slmcNumber}
                </p>
              </div>
            </div>

            <div className={`modal-slot-meter modal-slot-meter-${capacityTone}`}>
              <div className="modal-slot-meter-top">
                <span className="modal-slot-meter-label">
                  {detail.numbersRemaining > 0
                    ? `${detail.numbersRemaining} appointment number${detail.numbersRemaining === 1 ? "" : "s"} remaining`
                    : "Session fully booked"}
                </span>
                <strong>
                  {detail.numbersRemaining} / {detail.maxPatients}
                </strong>
              </div>
              <div className="slot-bar-track" aria-hidden="true">
                <div
                  className={`slot-bar-fill slot-bar-${capacityTone}`}
                  style={{ width: `${capacityPct}%` }}
                />
              </div>
              {cutoffLabel && (
                <p className="modal-cutoff-hint">
                  Booking closes {cutoffLabel} (Colombo time)
                </p>
              )}
            </div>

            <dl className="detail-grid">
              <div>
                <dt>Date</dt>
                <dd>
                  {dateInfo?.relativeTag ? `${dateInfo.relativeTag} · ` : ""}
                  {dateInfo?.label ?? detail.sessionDate}
                </dd>
              </div>
              <div>
                <dt>Session Time</dt>
                <dd>
                  {formatSessionTime(detail.startTime)} – {formatSessionTime(detail.endTime)}
                </dd>
              </div>
              <div>
                <dt>Consultation Mode</dt>
                <dd>
                  <span
                    className={
                      detail.sessionType === "ONLINE"
                        ? "type-badge type-online"
                        : "type-badge type-physical"
                    }
                  >
                    {detail.sessionType === "ONLINE" ? "Online Video" : "In-Clinic"}
                  </span>
                </dd>
              </div>
              <div>
                <dt>Consultation Fee</dt>
                <dd>
                  <strong>{formatFeeLkr(detail.fee)}</strong>
                </dd>
              </div>
              {detail.sessionType === "PHYSICAL" && detail.roomNumber && (
                <div>
                  <dt>Consultation Room</dt>
                  <dd>
                    {formatRoomLabel(detail.roomNumber)}
                    {detail.roomLocation ? ` · ${detail.roomLocation}` : ""}
                  </dd>
                </div>
              )}
              <div>
                <dt>Status</dt>
                <dd>
                  {detail.status}
                  {detail.delayMinutes > 0 ? ` (+${detail.delayMinutes} min delay)` : ""}
                </dd>
              </div>
              <div>
                <dt>Avg. Duration</dt>
                <dd>{detail.minutesPerPatient} min / patient</dd>
              </div>
            </dl>

            <div className={`modal-booking-callout ${detail.bookingOpen ? "callout-open" : "callout-closed"}`}>
              <p className="booking-status-note">
                {detail.bookingOpen
                  ? "This session is open for instant booking. Sign in or create a free patient account to reserve your token number."
                  : detail.numbersRemaining === 0
                    ? "All appointment numbers for this session have been reserved. Check another date for this specialist."
                    : "The booking window for this session has closed. Please select an upcoming session."}
              </p>
            </div>

            <div className="modal-actions">
              <button type="button" className="secondary-button" onClick={onClose}>
                Close
              </button>
              {detail.bookingOpen && (
                signedInUser?.role === "CUSTOMER" ? (
                  <Link
                    href={`/patient/appointments?sessionId=${detail.id}`}
                    className="primary-button mc-inline-btn"
                  >
                    <span>Proceed to Booking</span>
                    <AppIcon name="arrow-right" size={15} />
                  </Link>
                ) : (
                  <>
                    <Link href="/register" className="secondary-button">
                      New Patient
                    </Link>
                    <Link
                      href={`/login?next=${encodeURIComponent(`/patient/appointments?sessionId=${detail.id}`)}`}
                      className="primary-button"
                    >
                      Sign In to Book
                    </Link>
                  </>
                )
              )}
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
}
