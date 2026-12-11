"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import AppointmentConsultationPanels, {
    type AppointmentModalPanel,
} from "@/components/appointments/AppointmentConsultationPanels";
import { ApiError, apiGet } from "@/lib/api";
import {
    subscribeSessionAvailability,
    subscribeSessionQueue,
} from "@/lib/realtime-client";
import {
    cancelAppointment,
    createAppointment,
    fetchAppointmentHistory,
    fetchBookableSessions,
    type BookableSession,
    type CustomerAppointment,
    type PageResponse,
    type SessionType,
} from "@/lib/booking-contract";
import { formatDoctorDisplayName, formatRoomLabel } from "@/lib/public-discovery";

interface CustomerAppointmentsViewProps {
    date: string;
    type: SessionType | "";
    onDateChange: (value: string) => void;
    onTypeChange: (value: SessionType | "") => void;
    specialisationId?: string;
    onSpecialisationChange?: (value: string) => void;
    specialisations?: { id: number; name: string }[];
    doctorId?: string;
    onDoctorChange?: (value: string) => void;
    doctors?: { id: number; displayName: string }[];
    sessions: PageResponse<BookableSession> | null;
    sessionsLoading: boolean;
    sessionsError: string;
    sessionPage: number;
    onRetrySessions: () => void;
    onPreviousSessionPage: () => void;
    onNextSessionPage: () => void;
    bookingConfirmationId: number | null;
    bookingInFlightId: number | null;
    bookingError: string;
    bookingSuccess: CustomerAppointment | null;
    bookingReason?: string;
    onBookingReasonChange?: (value: string) => void;
    onRequestBooking: (sessionId: number) => void;
    onCancelBooking: () => void;
    onConfirmBooking: (sessionId: number) => void;
    history: PageResponse<CustomerAppointment> | null;
    historyLoading: boolean;
    historyError: string;
    historyPage: number;
    cancellationConfirmationId: number | null;
    cancellationInFlightId: number | null;
    cancellationError: string;
    cancellationSuccess: string;
    onRetryHistory: () => void;
    onPreviousHistoryPage: () => void;
    onNextHistoryPage: () => void;
    onRequestCancellation: (appointmentId: number) => void;
    onCancelCancellation: () => void;
    onConfirmCancellation: (appointmentId: number) => void;
    onOpenPanel?: (panel: AppointmentModalPanel) => void;
}

function formatTime(value: string): string {
    return value.slice(0, 5);
}

function formatFee(value: number): string {
    return `LKR ${value.toFixed(2)}`;
}

function formatColomboTimestamp(value: string): string {
    const parsed = new Date(value);
    if (Number.isNaN(parsed.getTime())) {
        return value.replace("T", " ");
    }
    return new Intl.DateTimeFormat("en-GB", {
        timeZone: "Asia/Colombo",
        year: "numeric",
        month: "short",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
        hour12: true,
    }).format(parsed);
}

function isUpcomingStatus(status: CustomerAppointment["status"]): boolean {
    return status === "BOOKED" || status === "ARRIVED" || status === "IN_CONSULTATION";
}

function availabilityLabel(remaining: number): {
    label: string;
    tone: "available" | "limited" | "full";
} {
    if (remaining === 0) {
        return { label: "Fully booked", tone: "full" };
    }
    if (remaining <= 3) {
        return { label: `${remaining} slot${remaining === 1 ? "" : "s"} left`, tone: "limited" };
    }
    return { label: `${remaining} slots available`, tone: "available" };
}

function canCancel(appointment: CustomerAppointment): boolean {
    return (appointment.status === "BOOKED" || appointment.status === "ARRIVED")
        && appointment.paymentStatus === "pending";
}

function PageControls({
    page,
    totalPages,
    label,
    onPrevious,
    onNext,
}: {
    page: number;
    totalPages: number;
    label: string;
    onPrevious: () => void;
    onNext: () => void;
}) {
    if (totalPages <= 1) {
        return null;
    }

    return (
        <nav className="booking-pagination" aria-label={`${label} pages`}>
            <button type="button" onClick={onPrevious} disabled={page === 0}>
                Previous
            </button>
            <span>Page {page + 1} of {totalPages}</span>
            <button
                type="button"
                onClick={onNext}
                disabled={page + 1 >= totalPages}
            >
                Next
            </button>
        </nav>
    );
}

export function CustomerAppointmentsView({
    date,
    type,
    onDateChange,
    onTypeChange,
    specialisationId = "",
    onSpecialisationChange,
    specialisations = [],
    doctorId = "",
    onDoctorChange,
    doctors = [],
    sessions,
    sessionsLoading,
    sessionsError,
    sessionPage,
    onRetrySessions,
    onPreviousSessionPage,
    onNextSessionPage,
    bookingConfirmationId,
    bookingInFlightId,
    bookingError,
    bookingSuccess,
    bookingReason = "",
    onBookingReasonChange,
    onRequestBooking,
    onCancelBooking,
    onConfirmBooking,
    history,
    historyLoading,
    historyError,
    historyPage,
    cancellationConfirmationId,
    cancellationInFlightId,
    cancellationError,
    cancellationSuccess,
    onRetryHistory,
    onPreviousHistoryPage,
    onNextHistoryPage,
    onRequestCancellation,
    onCancelCancellation,
    onConfirmCancellation,
    onOpenPanel,
}: CustomerAppointmentsViewProps) {
    return (
        <>
            <PageHeader
                title="My Appointments"
                description="Find a session, book an appointment, and manage your appointment history."
            />

            <section className="content-panel booking-panel" aria-labelledby="session-search-heading">
                <div className="booking-section-heading">
                    <h3 id="session-search-heading">Available sessions</h3>
                    <p>Availability is checked again by the server when you book.</p>
                </div>

                <div className="booking-filters">
                    <label className="booking-field">
                        <span>Date</span>
                        <input
                            type="date"
                            value={date}
                            onChange={(event) => onDateChange(event.target.value)}
                        />
                    </label>
                    <label className="booking-field">
                        <span>Session type</span>
                        <select
                            value={type}
                            onChange={(event) => {
                                const value = event.target.value;
                                onTypeChange(value === "PHYSICAL" || value === "ONLINE" ? value : "");
                            }}
                        >
                            <option value="">All types</option>
                            <option value="PHYSICAL">Physical</option>
                            <option value="ONLINE">Online</option>
                        </select>
                    </label>
                    {onSpecialisationChange && (
                        <label className="booking-field">
                            <span>Specialisation</span>
                            <select
                                value={specialisationId}
                                onChange={(event) => onSpecialisationChange(event.target.value)}
                            >
                                <option value="">All specialisations</option>
                                {specialisations.map((spec) => (
                                    <option key={spec.id} value={String(spec.id)}>
                                        {spec.name}
                                    </option>
                                ))}
                            </select>
                        </label>
                    )}
                    {onDoctorChange && (
                        <label className="booking-field">
                            <span>Doctor</span>
                            <select
                                value={doctorId}
                                onChange={(event) => onDoctorChange(event.target.value)}
                            >
                                <option value="">All doctors</option>
                                {doctors.map((doc) => (
                                    <option key={doc.id} value={String(doc.id)}>
                                        {formatDoctorDisplayName(doc.displayName)}
                                    </option>
                                ))}
                            </select>
                        </label>
                    )}
                </div>

                {bookingSuccess && (
                    <div className="booking-notice booking-notice-success" role="status">
                        <strong>Appointment booked.</strong>
                        <span>Reference: {bookingSuccess.bookingReference}</span>
                        <span>Appointment number: {bookingSuccess.appointmentNumber}</span>
                        <span>Estimated time: {formatColomboTimestamp(bookingSuccess.estimatedTime)} (Asia/Colombo)</span>
                        {bookingSuccess.roomNumber && (
                            <span>
                                Room: {formatRoomLabel(bookingSuccess.roomNumber)}
                                {bookingSuccess.roomLocation ? ` · ${bookingSuccess.roomLocation}` : ""}
                            </span>
                        )}
                    </div>
                )}
                {bookingError && (
                    <p className="booking-notice booking-notice-error" role="alert">
                        {bookingError}
                    </p>
                )}

                {sessionsLoading && <p role="status">Loading available sessions...</p>}
                {sessionsError && (
                    <div className="booking-notice booking-notice-error" role="alert">
                        <p>{sessionsError}</p>
                        <button type="button" onClick={onRetrySessions}>Retry</button>
                    </div>
                )}
                {!sessionsLoading && !sessionsError && sessions?.content.length === 0 && (
                    <p className="booking-empty">No bookable sessions match these filters.</p>
                )}
                {sessions && sessions.content.length > 0 && (
                    <div className="booking-list">
                        {sessions.content.map((session) => (
                            <article className="booking-card" key={session.sessionId}>
                                <div className="booking-card-heading">
                                    <div>
                                        <h4>{formatDoctorDisplayName(session.doctorName)}</h4>
                                        <p>{session.specialisationName}</p>
                                    </div>
                                    <div className="booking-card-tags">
                                        <span className="booking-status">{session.sessionType}</span>
                                        {(() => {
                                            const availability = availabilityLabel(session.availableAppointments);
                                            return (
                                                <span className={`availability-status availability-${availability.tone}`}>
                                                    {availability.label}
                                                </span>
                                            );
                                        })()}
                                    </div>
                                </div>
                                <dl className="booking-details">
                                    <div><dt>Date</dt><dd>{session.sessionDate}</dd></div>
                                    <div>
                                        <dt>Time</dt>
                                        <dd>{formatTime(session.startTime)}–{formatTime(session.endTime)}</dd>
                                    </div>
                                    <div><dt>Fee</dt><dd>{formatFee(session.fee)}</dd></div>
                                    <div>
                                        <dt>Availability</dt>
                                        <dd>
                                            <span>{session.availableAppointments} appointments available</span>
                                            <div
                                                className={`mc-slot-status mc-slot-${
                                                    session.availableAppointments === 0
                                                        ? "full"
                                                        : session.availableAppointments <= 3
                                                            ? "low"
                                                            : "open"
                                                }`}
                                                style={{ marginTop: "6px", width: "100%" }}
                                            >
                                                <div className="mc-slot-meter" aria-hidden="true">
                                                    <div
                                                        className="mc-slot-meter-fill"
                                                        style={{
                                                            width: `${
                                                                session.maxPatients > 0
                                                                    ? Math.max(
                                                                          0,
                                                                          Math.min(
                                                                              100,
                                                                              Math.round(
                                                                                  (session.availableAppointments
                                                                                      / session.maxPatients)
                                                                                      * 100,
                                                                              ),
                                                                          ),
                                                                      )
                                                                    : 0
                                                            }%`,
                                                        }}
                                                    />
                                                </div>
                                            </div>
                                        </dd>
                                    </div>
                                    {session.sessionType === "PHYSICAL" && session.roomNumber && (
                                        <div>
                                            <dt>Room</dt>
                                            <dd>
                                                {formatRoomLabel(session.roomNumber)}
                                                {session.roomLocation ? ` · ${session.roomLocation}` : ""}
                                            </dd>
                                        </div>
                                    )}
                                </dl>
                                {bookingConfirmationId === session.sessionId ? (
                                    <div className="booking-confirmation">
                                        <p>Confirm booking with {formatDoctorDisplayName(session.doctorName)}?</p>
                                        <label className="booking-field">
                                            <span>Reason for visit</span>
                                            <textarea
                                                rows={2}
                                                maxLength={500}
                                                placeholder="Briefly describe your symptoms or reason for consultation"
                                                value={bookingReason}
                                                onChange={(event) => onBookingReasonChange?.(event.target.value)}
                                            />
                                        </label>
                                        <div className="booking-actions">
                                            <button
                                                type="button"
                                                className="booking-button booking-button-primary"
                                                disabled={bookingInFlightId !== null}
                                                onClick={() => onConfirmBooking(session.sessionId)}
                                            >
                                                {bookingInFlightId === session.sessionId ? "Booking..." : "Confirm booking"}
                                            </button>
                                            <button
                                                type="button"
                                                className="booking-button"
                                                disabled={bookingInFlightId !== null}
                                                onClick={onCancelBooking}
                                            >
                                                Keep browsing
                                            </button>
                                        </div>
                                    </div>
                                ) : (
                                    <button
                                        type="button"
                                        className="booking-button booking-button-primary"
                                        disabled={session.availableAppointments === 0 || bookingInFlightId !== null}
                                        onClick={() => onRequestBooking(session.sessionId)}
                                    >
                                        {session.availableAppointments === 0 ? "Fully booked" : "Book this session"}
                                    </button>
                                )}
                            </article>
                        ))}
                    </div>
                )}
                {sessions && sessions.totalPages > 1 && (
                    <PageControls
                        page={sessionPage}
                        totalPages={sessions.totalPages}
                        label="Available sessions"
                        onPrevious={onPreviousSessionPage}
                        onNext={onNextSessionPage}
                    />
                )}
            </section>

            <section className="content-panel booking-panel" aria-labelledby="appointment-history-heading">
                <div className="booking-section-heading">
                    <h3 id="appointment-history-heading">Appointment history</h3>
                    <p>Only appointments associated with your customer account are shown.</p>
                </div>

                {cancellationSuccess && (
                    <p className="booking-notice booking-notice-success" role="status">
                        {cancellationSuccess}
                    </p>
                )}
                {cancellationError && (
                    <p className="booking-notice booking-notice-error" role="alert">
                        {cancellationError}
                    </p>
                )}
                {historyLoading && <p role="status">Loading your appointments...</p>}
                {historyError && (
                    <div className="booking-notice booking-notice-error" role="alert">
                        <p>{historyError}</p>
                        <button type="button" onClick={onRetryHistory}>Retry</button>
                    </div>
                )}
                {!historyLoading && !historyError && history?.content.length === 0 && (
                    <p className="booking-empty">You do not have any appointments yet.</p>
                )}
                {history && history.content.length > 0 && (() => {
                    const upcomingItems = history.content.filter((item) => isUpcomingStatus(item.status));
                    const pastItems = history.content.filter((item) => !isUpcomingStatus(item.status));
                    const groups = [
                        ...(upcomingItems.length > 0 ? [{ label: "Upcoming & active", items: upcomingItems }] : []),
                        ...(pastItems.length > 0 ? [{ label: "Past & closed", items: pastItems }] : []),
                    ];
                    const showGroupHeadings = upcomingItems.length > 0 && pastItems.length > 0;

                    return (
                        <div className="booking-list">
                            {groups.map((group) => (
                                <div key={group.label} style={{ display: "grid", gap: "12px" }}>
                                    {showGroupHeadings && (
                                        <h4 className="mc-eyebrow" style={{ margin: "4px 0 0", fontSize: "0.75rem" }}>
                                            {group.label} ({group.items.length})
                                        </h4>
                                    )}
                                    {group.items.map((appointment) => (
                            <article className="booking-card" key={appointment.appointmentId}>
                                <div className="booking-card-heading">
                                    <div>
                                        <h4>Appointment #{appointment.appointmentNumber}</h4>
                                        <p>{formatDoctorDisplayName(appointment.doctorName)} · {appointment.specialisationName}</p>
                                    </div>
                                    <span className="booking-status">{appointment.status.replace(/_/g, " ")}</span>
                                </div>
                                <dl className="booking-details">
                                    <div><dt>Date</dt><dd>{appointment.sessionDate}</dd></div>
                                    <div>
                                        <dt>Time</dt>
                                        <dd>{formatTime(appointment.startTime)}–{formatTime(appointment.endTime)}</dd>
                                    </div>
                                    <div><dt>Type</dt><dd>{appointment.sessionType}</dd></div>
                                    <div><dt>Payment</dt><dd>{appointment.paymentStatus}</dd></div>
                                    <div><dt>Fee</dt><dd>{formatFee(appointment.fee)}</dd></div>
                                    <div>
                                        <dt>Estimated time (Asia/Colombo)</dt>
                                        <dd>{formatColomboTimestamp(appointment.estimatedTime)}</dd>
                                    </div>
                                    <div><dt>Booking reference</dt><dd>{appointment.bookingReference}</dd></div>
                                    {appointment.reason && (
                                        <div><dt>Reason for visit</dt><dd>{appointment.reason}</dd></div>
                                    )}
                                    {(appointment.sessionStatus === "IN_PROGRESS" || appointment.nowServing != null) && (
                                        <div>
                                            <dt>Now serving</dt>
                                            <dd>
                                                {appointment.nowServing != null
                                                    ? `#${appointment.nowServing}`
                                                    : "Waiting to call first patient"}
                                            </dd>
                                        </div>
                                    )}
                                    {appointment.patientsAhead != null && (
                                        <div>
                                            <dt>Patients ahead</dt>
                                            <dd>{appointment.patientsAhead}</dd>
                                        </div>
                                    )}
                                    {appointment.sessionType === "PHYSICAL" && appointment.roomNumber && (
                                        <div>
                                            <dt>Room</dt>
                                            <dd>
                                                {formatRoomLabel(appointment.roomNumber)}
                                                {appointment.roomLocation ? ` · ${appointment.roomLocation}` : ""}
                                            </dd>
                                        </div>
                                    )}
                                </dl>
                                {cancellationConfirmationId === appointment.appointmentId ? (
                                    <div className="booking-confirmation">
                                        <p>
                                            Cancel appointment #{appointment.appointmentNumber}? Cancellation is only allowed
                                            at least three hours before the session; the server will verify eligibility.
                                        </p>
                                        <div className="booking-actions">
                                            <button
                                                type="button"
                                                className="booking-button booking-button-danger"
                                                disabled={cancellationInFlightId !== null}
                                                onClick={() => onConfirmCancellation(appointment.appointmentId)}
                                            >
                                                {cancellationInFlightId === appointment.appointmentId ? "Cancelling..." : "Confirm cancellation"}
                                            </button>
                                            <button
                                                type="button"
                                                className="booking-button"
                                                disabled={cancellationInFlightId !== null}
                                                onClick={onCancelCancellation}
                                            >
                                                Keep appointment
                                            </button>
                                        </div>
                                    </div>
                                ) : (
                                    <div className="booking-actions">
                                        {canCancel(appointment) && (
                                            <button
                                                type="button"
                                                className="booking-button booking-button-danger"
                                                disabled={cancellationInFlightId !== null}
                                                onClick={() => onRequestCancellation(appointment.appointmentId)}
                                            >
                                                Cancel appointment
                                            </button>
                                        )}
                                        {appointment.sessionType === "ONLINE"
                                            && (appointment.status === "IN_CONSULTATION" || appointment.status === "COMPLETED") && (
                                            <button
                                                type="button"
                                                className="booking-button booking-button-primary"
                                                onClick={() => onOpenPanel?.({ kind: "chat", appointment })}
                                            >
                                                {appointment.status === "IN_CONSULTATION"
                                                    ? "Join consultation chat"
                                                    : "View chat history"}
                                            </button>
                                        )}
                                        {(appointment.status === "IN_CONSULTATION" || appointment.status === "COMPLETED") && (
                                            <button
                                                type="button"
                                                className="booking-button"
                                                onClick={() => onOpenPanel?.({ kind: "summary", appointment })}
                                            >
                                                Summary &amp; Print
                                            </button>
                                        )}
                                        {appointment.status === "COMPLETED" && (
                                            <button
                                                type="button"
                                                className="booking-button"
                                                onClick={() => onOpenPanel?.({ kind: "feedback", appointment })}
                                            >
                                                Leave feedback
                                            </button>
                                        )}
                                    </div>
                                )}
                            </article>
                                    ))}
                                </div>
                            ))}
                        </div>
                    );
                })()}
                {history && history.totalPages > 1 && (
                    <PageControls
                        page={historyPage}
                        totalPages={history.totalPages}
                        label="Appointment history"
                        onPrevious={onPreviousHistoryPage}
                        onNext={onNextHistoryPage}
                    />
                )}
            </section>
        </>
    );
}

function safeErrorMessage(
    error: unknown,
    operation: "sessions" | "history" | "booking" | "cancellation",
): { message: string; unauthorized: boolean } {
    if (error instanceof ApiError) {
        if (error.status === 401) {
            return { message: "Your session has expired. Sign in again.", unauthorized: true };
        }
        if (error.status === 409 && error.message.includes("no linked customer profile")) {
            return { message: error.message, unauthorized: false };
        }
        if (error.status === 400) {
            return {
                message: "The request was invalid. Check the selected filters and try again.",
                unauthorized: false,
            };
        }
        if (error.status === 403) {
            return { message: "You do not have permission to perform this action.", unauthorized: false };
        }
        if (error.status === 404) {
            return {
                message: operation === "sessions"
                    ? "The session is no longer available."
                    : "The requested appointment or session was not found.",
                unauthorized: false,
            };
        }
        if (error.status === 409) {
            if (operation === "cancellation") {
                return {
                    message: "This appointment cannot be cancelled. It may be paid, already in progress, or within three hours of its session.",
                    unauthorized: false,
                };
            }
            if (operation === "booking") {
                return {
                    message: "This session cannot be booked. It may be full, unavailable, past its booking cutoff, or already booked by you.",
                    unauthorized: false,
                };
            }
        }
        if (error.status === 503 || error.status === 502) {
            return {
                message: "The appointment service is temporarily unavailable. Please try again.",
                unauthorized: false,
            };
        }
    }
    return {
        message: "A network error occurred. Check the connection and try again.",
        unauthorized: false,
    };
}

export default function CustomerAppointments() {
    const router = useRouter();
    const [date, setDate] = useState("");
    const [type, setType] = useState<SessionType | "">("");
    const [specialisationId, setSpecialisationId] = useState("");
    const [doctorId, setDoctorId] = useState("");
    const [specialisations, setSpecialisations] = useState<{ id: number; name: string }[]>([]);
    const [doctors, setDoctors] = useState<{ id: number; displayName: string }[]>([]);
    const preselectSessionIdRef = useRef<number | null>(null);
    const [sessionPage, setSessionPage] = useState(0);
    const [sessionRevision, setSessionRevision] = useState(0);
    const [sessions, setSessions] = useState<PageResponse<BookableSession> | null>(null);
    const [sessionsLoading, setSessionsLoading] = useState(true);
    const [sessionsError, setSessionsError] = useState("");
    const [historyPage, setHistoryPage] = useState(0);
    const [historyRevision, setHistoryRevision] = useState(0);
    const [history, setHistory] = useState<PageResponse<CustomerAppointment> | null>(null);
    const [historyLoading, setHistoryLoading] = useState(true);
    const [historyError, setHistoryError] = useState("");
    const [bookingConfirmationId, setBookingConfirmationId] = useState<number | null>(null);
    const [bookingReason, setBookingReason] = useState("");
    const [bookingInFlightId, setBookingInFlightId] = useState<number | null>(null);
    const [bookingError, setBookingError] = useState("");
    const [bookingSuccess, setBookingSuccess] = useState<CustomerAppointment | null>(null);
    const [cancellationConfirmationId, setCancellationConfirmationId] = useState<number | null>(null);
    const [cancellationInFlightId, setCancellationInFlightId] = useState<number | null>(null);
    const [cancellationError, setCancellationError] = useState("");
    const [cancellationSuccess, setCancellationSuccess] = useState("");
    const [activePanel, setActivePanel] = useState<AppointmentModalPanel | null>(null);

    useEffect(() => {
        if (typeof window !== "undefined") {
            const rawSessionId = new URLSearchParams(window.location.search).get("sessionId");
            if (rawSessionId && /^[1-9]\d{0,18}$/.test(rawSessionId)) {
                preselectSessionIdRef.current = Number(rawSessionId);
            }
        }
        let active = true;
        Promise.all([
            apiGet<{ id: number; name: string }[]>("/public/specialisations").catch(() => []),
            apiGet<{ content?: { id: number; displayName: string }[] }>("/public/doctors?size=50")
                .then((res) => (Array.isArray(res?.content) ? res.content : []))
                .catch(() => []),
        ]).then(([specList, docList]) => {
            if (!active) return;
            setSpecialisations(Array.isArray(specList) ? specList : []);
            setDoctors(docList);
        });
        return () => {
            active = false;
        };
    }, []);

    useEffect(() => {
        let current = true;
        const parsedDoctorId = doctorId ? Number(doctorId) : undefined;
        const parsedSpecId = specialisationId ? Number(specialisationId) : undefined;
        fetchBookableSessions(sessionPage, {
            date: date || undefined,
            type: type || undefined,
            doctorId: parsedDoctorId,
            specialisationId: parsedSpecId,
        }).then((result) => {
            if (current) {
                setSessions(result);
                if (preselectSessionIdRef.current !== null) {
                    const targetId = preselectSessionIdRef.current;
                    const match = result.content.find(
                        (item) => item.sessionId === targetId && item.availableAppointments > 0,
                    );
                    if (match) {
                        setBookingConfirmationId(match.sessionId);
                        preselectSessionIdRef.current = null;
                    }
                }
            }
        }).catch((error: unknown) => {
            if (!current) {
                return;
            }
            const outcome = safeErrorMessage(error, "sessions");
            setSessionsError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        }).finally(() => {
            if (current) {
                setSessionsLoading(false);
            }
        });
        return () => {
            current = false;
        };
    }, [date, doctorId, router, sessionPage, sessionRevision, specialisationId, type]);

    useEffect(() => {
        let current = true;
        fetchAppointmentHistory(historyPage).then((result) => {
            if (current) {
                setHistory(result);
            }
        }).catch((error: unknown) => {
            if (!current) {
                return;
            }
            const outcome = safeErrorMessage(error, "history");
            setHistoryError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        }).finally(() => {
            if (current) {
                setHistoryLoading(false);
            }
        });
        return () => {
            current = false;
        };
    }, [historyPage, historyRevision, router]);

    const visibleSessionIdsKey = Array.from(
        new Set((sessions?.content ?? []).map((s) => s.sessionId)),
    )
        .sort((a, b) => a - b)
        .join(",");

    useEffect(() => {
        if (!visibleSessionIdsKey) {
            return;
        }
        const visibleSessionIds = visibleSessionIdsKey.split(",").map(Number);
        const cleanups = visibleSessionIds.map((sessionId) =>
            subscribeSessionAvailability(sessionId, (payload) => {
                setSessions((prev) => {
                    if (!prev) return prev;
                    const closedForBooking =
                        payload.sessionStatus === "IN_PROGRESS"
                        || payload.sessionStatus === "COMPLETED"
                        || payload.sessionStatus === "CANCELLED";
                    return {
                        ...prev,
                        content: prev.content.map((item) =>
                            item.sessionId === payload.sessionId
                                ? {
                                    ...item,
                                    availableAppointments: closedForBooking ? 0 : payload.remainingSlots,
                                }
                                : item,
                        ),
                    };
                });
            }),
        );
        return () => {
            cleanups.forEach((cleanup) => cleanup());
        };
    }, [visibleSessionIdsKey]);

    const activeHistorySessionIdsKey = Array.from(
        new Set(
            (history?.content ?? [])
                .filter(
                    (item) =>
                        item.status === "BOOKED"
                        || item.status === "ARRIVED"
                        || item.status === "IN_CONSULTATION",
                )
                .map((item) => item.sessionId),
        ),
    )
        .sort((a, b) => a - b)
        .join(",");

    useEffect(() => {
        if (!activeHistorySessionIdsKey) {
            return;
        }
        const activeSessionIds = activeHistorySessionIdsKey.split(",").map(Number);
        const cleanups = activeSessionIds.map((sessionId) =>
            subscribeSessionQueue(sessionId, () => {
                setHistoryRevision((current) => current + 1);
            }),
        );
        return () => {
            cleanups.forEach((cleanup) => cleanup());
        };
    }, [activeHistorySessionIdsKey]);

    useEffect(() => {
        const hasLiveQueue = history?.content.some(
            (item) =>
                item.sessionStatus === "IN_PROGRESS"
                || item.status === "IN_CONSULTATION",
        );
        if (!hasLiveQueue) {
            return;
        }
        const intervalId = window.setInterval(() => {
            if (typeof document === "undefined" || document.visibilityState === "visible") {
                setHistoryRevision((current) => current + 1);
            }
        }, 15000);
        return () => window.clearInterval(intervalId);
    }, [history]);

    async function confirmBooking(sessionId: number) {
        const trimmedReason = bookingReason.trim();
        if (trimmedReason.length < 3 || trimmedReason.length > 500) {
            setBookingError("Please enter a reason for your visit (3 to 500 characters).");
            return;
        }
        setBookingInFlightId(sessionId);
        setBookingError("");
        setBookingSuccess(null);
        try {
            const result = await createAppointment(sessionId, trimmedReason);
            setBookingSuccess(result);
            setBookingConfirmationId(null);
            setBookingReason("");
            setHistoryLoading(true);
            setHistoryError("");
            setHistory(null);
            setSessionsLoading(true);
            setSessionsError("");
            setSessions(null);
            setHistoryRevision((current) => current + 1);
            setSessionRevision((current) => current + 1);
        } catch (error) {
            const outcome = safeErrorMessage(error, "booking");
            setBookingError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        } finally {
            setBookingInFlightId(null);
        }
    }

    async function confirmCancellation(appointmentId: number) {
        setCancellationInFlightId(appointmentId);
        setCancellationError("");
        setCancellationSuccess("");
        try {
            await cancelAppointment(appointmentId);
            setCancellationConfirmationId(null);
            setCancellationSuccess("Appointment cancelled. Its history and appointment number remain permanently recorded.");
            setHistoryLoading(true);
            setHistoryError("");
            setHistory(null);
            setSessionsLoading(true);
            setSessionsError("");
            setSessions(null);
            setHistoryRevision((current) => current + 1);
            setSessionRevision((current) => current + 1);
        } catch (error) {
            const outcome = safeErrorMessage(error, "cancellation");
            setCancellationError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        } finally {
            setCancellationInFlightId(null);
        }
    }

    return (
        <>
        <CustomerAppointmentsView
            date={date}
            type={type}
            onDateChange={(value) => {
                setDate(value);
                setSessionPage(0);
                setBookingConfirmationId(null);
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
            }}
            onTypeChange={(value) => {
                setType(value);
                setSessionPage(0);
                setBookingConfirmationId(null);
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
            }}
            specialisationId={specialisationId}
            specialisations={specialisations}
            onSpecialisationChange={(value) => {
                setSpecialisationId(value);
                setSessionPage(0);
                setBookingConfirmationId(null);
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
            }}
            doctorId={doctorId}
            doctors={doctors}
            onDoctorChange={(value) => {
                setDoctorId(value);
                setSessionPage(0);
                setBookingConfirmationId(null);
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
            }}
            sessions={sessions}
            sessionsLoading={sessionsLoading}
            sessionsError={sessionsError}
            sessionPage={sessionPage}
            onRetrySessions={() => {
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
                setSessionRevision((current) => current + 1);
            }}
            onPreviousSessionPage={() => {
                setSessionsLoading(true);
                setSessionsError("");
                setSessions(null);
                setSessionPage((current) => Math.max(0, current - 1));
            }}
            onNextSessionPage={() => {
                if (sessions && sessionPage + 1 < sessions.totalPages) {
                    setSessionsLoading(true);
                    setSessionsError("");
                    setSessions(null);
                    setSessionPage((current) => current + 1);
                }
            }}
            bookingConfirmationId={bookingConfirmationId}
            bookingInFlightId={bookingInFlightId}
            bookingError={bookingError}
            bookingSuccess={bookingSuccess}
            bookingReason={bookingReason}
            onBookingReasonChange={(value) => {
                setBookingReason(value);
                if (bookingError) {
                    setBookingError("");
                }
            }}
            onRequestBooking={(sessionId) => {
                setBookingError("");
                setBookingReason("");
                setBookingConfirmationId(sessionId);
            }}
            onCancelBooking={() => {
                setBookingConfirmationId(null);
                setBookingReason("");
            }}
            onConfirmBooking={(sessionId) => void confirmBooking(sessionId)}
            history={history}
            historyLoading={historyLoading}
            historyError={historyError}
            historyPage={historyPage}
            cancellationConfirmationId={cancellationConfirmationId}
            cancellationInFlightId={cancellationInFlightId}
            cancellationError={cancellationError}
            cancellationSuccess={cancellationSuccess}
            onRetryHistory={() => {
                setHistoryLoading(true);
                setHistoryError("");
                setHistory(null);
                setHistoryRevision((current) => current + 1);
            }}
            onPreviousHistoryPage={() => {
                setHistoryLoading(true);
                setHistoryError("");
                setHistory(null);
                setHistoryPage((current) => Math.max(0, current - 1));
            }}
            onNextHistoryPage={() => {
                if (history && historyPage + 1 < history.totalPages) {
                    setHistoryLoading(true);
                    setHistoryError("");
                    setHistory(null);
                    setHistoryPage((current) => current + 1);
                }
            }}
            onRequestCancellation={(appointmentId) => {
                setCancellationError("");
                setCancellationConfirmationId(appointmentId);
            }}
            onCancelCancellation={() => setCancellationConfirmationId(null)}
            onConfirmCancellation={(appointmentId) => void confirmCancellation(appointmentId)}
            onOpenPanel={(panel) => setActivePanel(panel)}
        />
        <AppointmentConsultationPanels
            panel={activePanel}
            onClose={() => setActivePanel(null)}
        />
        </>
    );
}
