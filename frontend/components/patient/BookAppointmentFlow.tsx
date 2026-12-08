"use client";

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError, apiGet, apiPost } from "@/lib/api";
import {
  sanitizeBookingFieldErrors,
  validateBookingFields,
} from "@/lib/appointment-booking";
import type {
  AppointmentBookingResponse,
  BookingFieldErrors,
} from "@/lib/appointment-booking";
import {
  formatFeeLkr,
  formatSessionTime,
} from "@/lib/public-discovery";
import type {
  PublicDoctorDiscoveryItem,
  PublicDoctorSearchResponse,
  PublicSessionSummary,
  PublicSpecialisation,
} from "@/lib/public-discovery";
import { applyAvailabilityUpdateToDoctors } from "@/lib/stomp-realtime-client";
import { useAvailabilityRealtime } from "@/lib/use-session-realtime";

interface SelectedSessionContext {
  doctor: PublicDoctorDiscoveryItem;
  session: PublicSessionSummary;
}

interface BookAppointmentFlowProps {
  initialSessionId?: number | null;
  onBooked?: () => void;
}

export default function BookAppointmentFlow({
  initialSessionId = null,
  onBooked,
}: BookAppointmentFlowProps) {
  const [specialisations, setSpecialisations] = useState<PublicSpecialisation[]>([]);
  const [nameFilter, setNameFilter] = useState("");
  const [specFilter, setSpecFilter] = useState("");
  const [typeFilter, setTypeFilter] = useState<"" | "PHYSICAL" | "ONLINE">("");
  const [dateFilter, setDateFilter] = useState("");
  const [appliedQuery, setAppliedQuery] = useState("size=20");

  const [doctors, setDoctors] = useState<PublicDoctorDiscoveryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [refreshNonce, setRefreshNonce] = useState(0);

  const [selected, setSelected] = useState<SelectedSessionContext | null>(null);
  const [reason, setReason] = useState("");
  const [fieldErrors, setFieldErrors] = useState<BookingFieldErrors>({});
  const [submitError, setSubmitError] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [confirmation, setConfirmation] = useState<AppointmentBookingResponse | null>(null);

  const { status: availabilityStatus } = useAvailabilityRealtime({
    onUpdate: (update) => {
      setDoctors((current) => applyAvailabilityUpdateToDoctors(current, update));
      setSelected((current) => {
        if (!current || current.session.id !== update.sessionId) {
          return current;
        }
        const nextRemaining = Math.max(0, update.numbersRemaining);
        return {
          ...current,
          session: {
            ...current.session,
            numbersRemaining: nextRemaining,
            maxPatients: update.maxPatients,
            bookingOpen: update.bookingOpen && nextRemaining > 0,
          },
        };
      });
    },
    onReconnect: () => {
      setRefreshNonce((current) => current + 1);
    },
  });

  useEffect(() => {
    let cancelled = false;
    async function loadSpecs() {
      try {
        const data = await apiGet<PublicSpecialisation[]>("/public/specialisations");
        if (!cancelled) {
          setSpecialisations(data);
        }
      } catch {
        // Keep booking page functional even if specialisation list fails.
      }
    }
    void loadSpecs();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    async function loadSessions() {
      try {
        const data = await apiGet<PublicDoctorSearchResponse>(`/public/doctors?${appliedQuery}`);
        if (!cancelled) {
          setDoctors(data.items);
          setLoadError("");

          if (initialSessionId !== null) {
            for (const doctor of data.items) {
              const match = doctor.sessions.find(
                (session) => session.id === initialSessionId && session.bookingOpen,
              );
              if (match) {
                setSelected((current) => current ?? { doctor, session: match });
                break;
              }
            }
          }
        }
      } catch (requestError) {
        if (!cancelled) {
          setLoadError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load available sessions.",
          );
          setDoctors([]);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }
    void loadSessions();
    return () => {
      cancelled = true;
    };
  }, [appliedQuery, refreshNonce, initialSessionId]);

  function handleFilterSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const params = new URLSearchParams();
    if (nameFilter.trim()) {
      params.set("name", nameFilter.trim());
    }
    if (specFilter) {
      params.set("specialisation", specFilter);
    }
    if (typeFilter) {
      params.set("sessionType", typeFilter);
    }
    if (dateFilter) {
      params.set("date", dateFilter);
    }
    params.set("size", "20");
    setLoading(true);
    setLoadError("");
    setAppliedQuery(params.toString());
  }

  function handleClearFilters() {
    setNameFilter("");
    setSpecFilter("");
    setTypeFilter("");
    setDateFilter("");
    setLoading(true);
    setLoadError("");
    setAppliedQuery("size=20");
  }

  function handleSelectSession(doctor: PublicDoctorDiscoveryItem, session: PublicSessionSummary) {
    setSelected({ doctor, session });
    setConfirmation(null);
    setSubmitError("");
    setFieldErrors((current) => {
      const next = { ...current };
      delete next.sessionId;
      return next;
    });
  }

  async function handleBookSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError("");
    setConfirmation(null);

    const sessionId = selected?.session.id ?? null;
    const clientErrors = validateBookingFields(sessionId, reason);
    if (Object.keys(clientErrors).length > 0) {
      setFieldErrors(clientErrors);
      setSubmitError("Please fix the highlighted fields before booking.");
      return;
    }

    setFieldErrors({});
    setSubmitting(true);
    try {
      const result = await apiPost<AppointmentBookingResponse>("/appointments", {
        sessionId,
        reason: reason.trim(),
      });
      setConfirmation(result);
      setReason("");
      setSelected(null);
      setLoading(true);
      setRefreshNonce((current) => current + 1);
      onBooked?.();
    } catch (requestError) {
      if (requestError instanceof ApiRequestError) {
        const serverFieldErrors = sanitizeBookingFieldErrors(requestError.fieldErrors);
        if (serverFieldErrors) {
          setFieldErrors(serverFieldErrors);
        }
        setSubmitError(requestError.message);
      } else {
        setSubmitError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to complete appointment booking.",
        );
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="booking-page-stack">
      {confirmation && (
        <section
          className="booking-confirmation"
          role="status"
          aria-labelledby="booking-confirmation-heading"
        >
          <div className="booking-confirmation-header">
            <div>
              <span className="availability-badge availability-open">Appointment Confirmed</span>
              <h3 id="booking-confirmation-heading">
                Appointment #{confirmation.appointmentNumber} — {confirmation.doctorName}
              </h3>
              <p className="doctor-meta">{confirmation.specialisationName}</p>
            </div>
            <div className="booking-ref-box">
              <span>Booking Reference</span>
              <strong>{confirmation.bookingReference}</strong>
            </div>
          </div>

          <dl className="detail-grid">
            <div>
              <dt>Date &amp; Session Time</dt>
              <dd>
                {confirmation.sessionDate} · {formatSessionTime(confirmation.startTime)} –{" "}
                {formatSessionTime(confirmation.endTime)}
              </dd>
            </div>
            <div>
              <dt>Estimated Time (Asia/Colombo)</dt>
              <dd>
                <strong>{formatSessionTime(confirmation.estimatedTime)}</strong>
              </dd>
            </div>
            <div>
              <dt>Session Type</dt>
              <dd>
                <span
                  className={
                    confirmation.sessionType === "ONLINE"
                      ? "type-badge type-online"
                      : "type-badge type-physical"
                  }
                >
                  {confirmation.sessionType}
                </span>
              </dd>
            </div>
            {confirmation.sessionType === "PHYSICAL" && confirmation.roomNumber && (
              <div>
                <dt>Room</dt>
                <dd>
                  {confirmation.roomNumber}
                  {confirmation.roomLocation ? ` (${confirmation.roomLocation})` : ""}
                </dd>
              </div>
            )}
            <div>
              <dt>Consultation Fee</dt>
              <dd>{formatFeeLkr(confirmation.fee)}</dd>
            </div>
            <div>
              <dt>Status / Payment</dt>
              <dd>
                {confirmation.status} · {confirmation.paymentStatus}
              </dd>
            </div>
          </dl>
        </section>
      )}

      <div className="booking-grid">
        <section className="booking-sessions-panel" aria-label="Available sessions">
          <div className="appointments-toolbar">
            <h3>1. Select an Available Session</h3>
            <span
              className={
                availabilityStatus === "connected"
                  ? "realtime-pill realtime-connected"
                  : "realtime-pill realtime-reconnecting"
              }
              role="status"
            >
              {availabilityStatus === "connected"
                ? "Live Slots · Connected"
                : availabilityStatus === "reconnecting"
                  ? "Live Slots · Reconnecting..."
                  : "Live Slots · Connecting..."}
            </span>
          </div>

          <form className="booking-filter-bar" onSubmit={handleFilterSubmit}>
            <input
              type="text"
              placeholder="Doctor name"
              aria-label="Filter by doctor name"
              value={nameFilter}
              onChange={(event) => setNameFilter(event.target.value)}
            />
            <select
              aria-label="Filter by specialisation"
              value={specFilter}
              onChange={(event) => setSpecFilter(event.target.value)}
            >
              <option value="">All Specialisations</option>
              {specialisations.map((spec) => (
                <option key={spec.id} value={String(spec.id)}>
                  {spec.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Filter by session type"
              value={typeFilter}
              onChange={(event) =>
                setTypeFilter(event.target.value as "" | "PHYSICAL" | "ONLINE")
              }
            >
              <option value="">Physical &amp; Online</option>
              <option value="PHYSICAL">Physical</option>
              <option value="ONLINE">Online</option>
            </select>
            <input
              type="date"
              aria-label="Filter by session date"
              value={dateFilter}
              onChange={(event) => setDateFilter(event.target.value)}
            />
            <div className="discovery-filter-actions">
              <button type="submit" className="primary-button">
                Filter
              </button>
              <button type="button" className="secondary-button" onClick={handleClearFilters}>
                Clear
              </button>
            </div>
          </form>

          {loading ? (
            <p className="discovery-status" role="status">
              Loading available sessions...
            </p>
          ) : loadError ? (
            <div className="profile-state" role="alert">
              <p className="auth-error">{loadError}</p>
              <button
                type="button"
                className="primary-button"
                onClick={() => {
                  setLoading(true);
                  setLoadError("");
                  setRefreshNonce((current) => current + 1);
                }}
              >
                Try Again
              </button>
            </div>
          ) : doctors.length === 0 ? (
            <p className="discovery-status" role="status">
              No matching doctors or open sessions found for the selected filters.
            </p>
          ) : (
            <div className="booking-doctor-list">
              {doctors.map((doctor) => (
                <article key={doctor.id} className="booking-doctor-group">
                  <div className="doctor-card-header">
                    <div>
                      <h4>{doctor.displayName}</h4>
                      <p className="doctor-meta">
                        {doctor.specialisationName} · {doctor.qualifications || "Consultant"}
                      </p>
                    </div>
                    <span className="spec-badge">{formatFeeLkr(doctor.consultationFee)}</span>
                  </div>

                  {doctor.sessions.length === 0 ? (
                    <p className="discovery-status">No upcoming sessions available.</p>
                  ) : (
                    <ul className="session-list">
                      {doctor.sessions.map((session) => {
                        const isSelected = selected?.session.id === session.id;
                        return (
                          <li
                            key={session.id}
                            className={
                              isSelected ? "session-item session-item-selected" : "session-item"
                            }
                          >
                            <div className="session-item-top">
                              <span className="session-date">
                                {session.sessionDate} · {formatSessionTime(session.startTime)} –{" "}
                                {formatSessionTime(session.endTime)}
                              </span>
                              <span
                                className={
                                  session.sessionType === "ONLINE"
                                    ? "type-badge type-online"
                                    : "type-badge type-physical"
                                }
                              >
                                {session.sessionType}
                              </span>
                            </div>

                            <div className="session-item-meta">
                              <span>{formatFeeLkr(session.fee)}</span>
                              {session.sessionType === "PHYSICAL" && session.roomNumber && (
                                <span>
                                  Room {session.roomNumber}
                                  {session.roomLocation ? ` (${session.roomLocation})` : ""}
                                </span>
                              )}
                              <span
                                className={
                                  session.numbersRemaining > 0
                                    ? "availability-badge availability-open"
                                    : "availability-badge availability-full"
                                }
                              >
                                {session.numbersRemaining} slot
                                {session.numbersRemaining === 1 ? "" : "s"} left
                              </span>
                            </div>

                            <div className="session-item-footer">
                              <span className="session-status-text">
                                {session.bookingOpen
                                  ? `${session.status} · Open for booking`
                                  : session.numbersRemaining === 0
                                    ? "Full"
                                    : "Booking closed"}
                              </span>
                              <button
                                type="button"
                                className={isSelected ? "secondary-button" : "primary-button"}
                                disabled={!session.bookingOpen}
                                onClick={() => handleSelectSession(doctor, session)}
                              >
                                {isSelected ? "Selected" : "Select Session"}
                              </button>
                            </div>
                          </li>
                        );
                      })}
                    </ul>
                  )}
                </article>
              ))}
            </div>
          )}
        </section>

        <section className="booking-form-panel" aria-label="Confirm appointment booking">
          <h3>2. Enter Reason &amp; Confirm Booking</h3>

          {selected ? (
            <div className="selected-session-summary">
              <strong>{selected.doctor.displayName}</strong>
              <p className="doctor-meta">{selected.doctor.specialisationName}</p>
              <p className="doctor-meta">
                {selected.session.sessionDate} · {formatSessionTime(selected.session.startTime)} –{" "}
                {formatSessionTime(selected.session.endTime)} ({selected.session.sessionType})
              </p>
              {selected.session.sessionType === "PHYSICAL" && selected.session.roomNumber && (
                <p className="doctor-meta">
                  Room {selected.session.roomNumber}
                  {selected.session.roomLocation ? ` — ${selected.session.roomLocation}` : ""}
                </p>
              )}
              <p className="doctor-meta">
                Fee: <strong>{formatFeeLkr(selected.session.fee)}</strong> ·{" "}
                {selected.session.numbersRemaining} slot
                {selected.session.numbersRemaining === 1 ? "" : "s"} remaining
              </p>
            </div>
          ) : (
            <p className="discovery-status">
              Choose an open physical or online session from the list to book your appointment
              number.
            </p>
          )}

          {fieldErrors.sessionId && (
            <p className="auth-field-error" role="alert">
              {fieldErrors.sessionId}
            </p>
          )}

          <form className="auth-form" onSubmit={handleBookSubmit} noValidate>
            <div className="auth-field">
              <label htmlFor="booking-reason">Reason for Visit</label>
              <textarea
                id="booking-reason"
                name="reason"
                rows={4}
                maxLength={500}
                required
                placeholder="Briefly describe your symptoms or consultation reason (encrypted at rest)..."
                value={reason}
                onChange={(event) => {
                  setReason(event.target.value);
                  if (fieldErrors.reason) {
                    setFieldErrors((current) => {
                      const next = { ...current };
                      delete next.reason;
                      return next;
                    });
                  }
                  if (submitError) {
                    setSubmitError("");
                  }
                }}
                aria-invalid={Boolean(fieldErrors.reason)}
                aria-describedby={
                  fieldErrors.reason
                    ? "booking-reason-error booking-reason-hint"
                    : "booking-reason-hint"
                }
                className={fieldErrors.reason ? "input-invalid" : undefined}
              />
              <p id="booking-reason-hint" className="auth-hint">
                {reason.trim().length}/500 characters · Protected with AES-256-GCM encryption; only
                you and your treating doctor can view clinical details.
              </p>
              {fieldErrors.reason && (
                <p id="booking-reason-error" className="auth-field-error" role="alert">
                  {fieldErrors.reason}
                </p>
              )}
            </div>

            {submitError && (
              <p className="auth-error" role="alert">
                {submitError}
              </p>
            )}

            <button
              type="submit"
              className="primary-button"
              disabled={submitting || !selected}
            >
              {submitting ? "Booking Appointment..." : "Confirm Booking"}
            </button>
          </form>
        </section>
      </div>
    </div>
  );
}
