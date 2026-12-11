"use client";

import AppIcon from "@/components/common/AppIcon";
import ConsultationPanel from "@/components/doctor/ConsultationPanel";
import { apiGet, apiPost } from "@/lib/api";
import {
    DOCTOR_APPOINTMENT_PAGE_SIZE,
    type DoctorAppointment,
    type DoctorSession,
    type PageResponse,
} from "@/lib/doctor-schedule";
import { formatRoomLabel, formatSessionTime } from "@/lib/public-discovery";
import { subscribeSessionQueue } from "@/lib/realtime-client";
import { useCallback, useEffect, useRef, useState } from "react";

const SESSION_PAGE_SIZE = 20;

// Appointments that have an active or completed consultation record.
const CONSULTED_STATUSES = ["IN_CONSULTATION", "COMPLETED"];

function errorMessage(err: unknown, fallback: string): string {
    return err instanceof Error ? err.message : fallback;
}

function formatStatusLabel(status: string): string {
    switch (status.toUpperCase()) {
        case "IN_PROGRESS":
            return "In Progress";
        case "IN_CONSULTATION":
            return "In Consultation";
        case "NO_SHOW":
            return "No-Show";
        case "SCHEDULED":
            return "Scheduled";
        case "OPEN":
            return "Open";
        case "BOOKED":
            return "Booked";
        case "ARRIVED":
            return "Arrived";
        case "COMPLETED":
            return "Completed";
        case "CANCELLED":
            return "Cancelled";
        default:
            return status.replace(/_/g, " ");
    }
}

function statusBadgeTone(status: string): string {
    switch (status.toUpperCase()) {
        case "IN_PROGRESS":
        case "IN_CONSULTATION":
            return "doc-badge-live";
        case "ARRIVED":
        case "COMPLETED":
        case "PAID":
            return "doc-badge-success";
        case "SCHEDULED":
        case "OPEN":
        case "BOOKED":
            return "doc-badge-navy";
        case "PENDING":
            return "doc-badge-warning";
        case "NO_SHOW":
        case "CANCELLED":
        case "FAILED":
            return "doc-badge-danger";
        default:
            return "doc-badge-muted";
    }
}

function formatPaymentLabel(status: string): string {
    if (!status) return "—";
    const normalized = status.replace(/_/g, " ").toLowerCase();
    return normalized.charAt(0).toUpperCase() + normalized.slice(1);
}

function shortBookingRef(reference: string): string {
    if (!reference) return "—";
    return reference.length > 12 ? `${reference.slice(0, 8).toUpperCase()}…` : reference;
}

export default function DoctorAppointmentsPage() {
    const [sessionPage, setSessionPage] = useState(0);
    const [sessions, setSessions] = useState<PageResponse<DoctorSession> | null>(null);
    const [sessionsError, setSessionsError] = useState("");
    const [selectedId, setSelectedId] = useState<number | null>(null);
    const [appointments, setAppointments] = useState<PageResponse<DoctorAppointment> | null>(null);
    const [appointmentsError, setAppointmentsError] = useState("");
    const [loadingAppointments, setLoadingAppointments] = useState(false);
    const [actionError, setActionError] = useState("");
    const [busy, setBusy] = useState(false);
    const [confirmEndSessionId, setConfirmEndSessionId] = useState<number | null>(null);
    const [openConsultationId, setOpenConsultationId] = useState<number | null>(null);
    // The session the doctor has selected now. A slow refresh for another session must not overwrite the list.
    const selectedIdRef = useRef<number | null>(null);
    const sessionPageRef = useRef(0);

    const selected = sessions?.content.find((session) => session.id === selectedId) ?? null;

    useEffect(() => {
        sessionPageRef.current = sessionPage;
        let cancelled = false;
        apiGet<PageResponse<DoctorSession>>(
            `/doctor/sessions?page=${sessionPage}&size=${SESSION_PAGE_SIZE}`,
        )
            .then((data) => {
                if (cancelled) return;
                setSessions(data);
                setSessionsError("");
                if (selectedIdRef.current === null && typeof window !== "undefined") {
                    const param = new URLSearchParams(window.location.search).get("sessionId");
                    const parsed = param ? Number(param) : NaN;
                    if (Number.isInteger(parsed) && parsed > 0 && data.content.some((s) => s.id === parsed)) {
                        selectedIdRef.current = parsed;
                        setSelectedId(parsed);
                        setLoadingAppointments(true);
                    }
                }
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setSessionsError(errorMessage(err, "Could not load sessions"));
                }
            });
        return () => {
            cancelled = true;
        };
    }, [sessionPage]);

    // Reloads the session list and the selected session's appointments after a queue action.
    const refreshAfterAction = useCallback(async (sessionId: number) => {
        const [sessionData, appointmentData] = await Promise.all([
            apiGet<PageResponse<DoctorSession>>(
                `/doctor/sessions?page=${sessionPageRef.current}&size=${SESSION_PAGE_SIZE}`,
            ),
            apiGet<PageResponse<DoctorAppointment>>(
                `/doctor/sessions/${sessionId}/appointments?page=0&size=${DOCTOR_APPOINTMENT_PAGE_SIZE}`,
            ),
        ]);
        setSessions(sessionData);
        if (selectedIdRef.current === sessionId) {
            setAppointments(appointmentData);
        }
    }, []);

    useEffect(() => {
        if (selectedId === null) return;
        let cancelled = false;
        apiGet<PageResponse<DoctorAppointment>>(
            `/doctor/sessions/${selectedId}/appointments?page=0&size=${DOCTOR_APPOINTMENT_PAGE_SIZE}`,
        )
            .then((data) => {
                if (!cancelled) setAppointments(data);
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setAppointmentsError(errorMessage(err, "Could not load appointments"));
                }
            })
            .finally(() => {
                if (!cancelled) setLoadingAppointments(false);
            });
        const unsubscribeQueue = subscribeSessionQueue(selectedId, () => {
            if (!cancelled) {
                void refreshAfterAction(selectedId).catch(() => undefined);
            }
        });
        return () => {
            cancelled = true;
            unsubscribeQueue();
        };
    }, [refreshAfterAction, selectedId]);

    function selectSession(session: DoctorSession) {
        selectedIdRef.current = session.id;
        setSelectedId(session.id);
        setOpenConsultationId(null);
        setAppointments(null);
        setAppointmentsError("");
        setActionError("");
        setLoadingAppointments(true);
    }

    async function runQueueAction(sessionId: number, path: string) {
        setBusy(true);
        setActionError("");
        try {
            await apiPost(`/doctor/sessions/${sessionId}${path}`, {});
            await refreshAfterAction(sessionId);
        } catch (err: unknown) {
            setActionError(errorMessage(err, "The action could not be completed"));
            // Reload the lists so the screen shows the server's current state.
            await refreshAfterAction(sessionId).catch(() => undefined);
        } finally {
            setBusy(false);
        }
    }

    // A patient can be completed only when they are the one being called now.
    function isCurrentPatient(appointment: DoctorAppointment, session: DoctorSession): boolean {
        return appointment.status.toUpperCase() === "IN_CONSULTATION"
            && appointment.appointmentNumber === session.currentAppointmentNumber;
    }

    // A patient can be marked no-show if currently in consultation, or if a BOOKED patient never attended.
    function canMarkNoShow(appointment: DoctorAppointment, session: DoctorSession): boolean {
        if (session.status.toUpperCase() !== "IN_PROGRESS") {
            return false;
        }
        if (isCurrentPatient(appointment, session)) {
            return true;
        }
        return appointment.status.toUpperCase() === "BOOKED";
    }

    const activeSessionsCount = sessions
        ? sessions.content.filter((s) => s.status.toUpperCase() === "IN_PROGRESS").length
        : 0;
    const scheduledSessionsCount = sessions
        ? sessions.content.filter((s) => {
            const st = s.status.toUpperCase();
            return st === "SCHEDULED" || st === "OPEN";
        }).length
        : 0;

    const waitingCountInSelected = selected && appointments
        ? appointments.content.filter((a) => {
            const st = a.status.toUpperCase();
            return st === "BOOKED" || st === "ARRIVED";
        }).length
        : 0;

    const activeConsultationInSelected = selected && appointments
        ? appointments.content.find((a) => a.status.toUpperCase() === "IN_CONSULTATION") ?? null
        : null;

    return (
        <div className="doc-workspace">
            {/* Clinical Header Banner */}
            <section className="doc-hero" aria-label="Doctor appointments overview">
                <div className="doc-hero-copy">
                    <span className="doc-hero-kicker">Doctor Portal · Live Clinic Queue</span>
                    <h2>Appointments &amp; Consultations</h2>
                    <p>
                        Manage your assigned sessions, call the next patient in queue, record
                        encrypted consultation notes, and chat in online visits.
                    </p>
                </div>

                <div className="doc-hero-stats">
                    <div className="doc-hero-stat">
                        <span className="doc-hero-stat-label">Assigned</span>
                        <strong className="tabular-nums">
                            {sessions ? sessions.totalElements : "—"}
                        </strong>
                    </div>
                    <div className="doc-hero-stat doc-hero-stat-live">
                        <span className="doc-hero-stat-label">In Progress</span>
                        <strong className="tabular-nums">
                            {sessions ? activeSessionsCount : "—"}
                        </strong>
                    </div>
                    <div className="doc-hero-stat">
                        <span className="doc-hero-stat-label">Scheduled</span>
                        <strong className="tabular-nums">
                            {sessions ? scheduledSessionsCount : "—"}
                        </strong>
                    </div>
                </div>
            </section>

            {/* My Sessions Card */}
            <section className="doc-card" aria-labelledby="doctor-sessions-heading">
                <div className="doc-card-head">
                    <div>
                        <span className="doc-card-kicker">Assigned Schedule</span>
                        <h3 id="doctor-sessions-heading">My Sessions</h3>
                    </div>
                    {sessions && (
                        <span className="doc-count-pill tabular-nums">
                            {sessions.totalElements} session{sessions.totalElements === 1 ? "" : "s"}
                        </span>
                    )}
                </div>

                {sessionsError && (
                    <div className="doc-alert doc-alert-danger" role="alert">
                        <AppIcon name="alert-triangle" size={16} />
                        <span>{sessionsError}</span>
                    </div>
                )}

                {!sessions && !sessionsError && (
                    <p className="doc-status-msg" role="status">Loading sessions...</p>
                )}

                {sessions && sessions.content.length === 0 && (
                    <div className="doc-empty">
                        <AppIcon name="calendar" size={20} />
                        <p>No sessions are assigned to you yet.</p>
                    </div>
                )}

                {sessions && sessions.content.length > 0 && (
                    <>
                        <div className="doc-table-wrap">
                            <table className="doc-table">
                                <caption className="sr-only">Sessions assigned to you</caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Date</th>
                                        <th scope="col">Start Time</th>
                                        <th scope="col" className="optional-column">Mode &amp; Room</th>
                                        <th scope="col" className="optional-column">Capacity</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {sessions.content.map((session) => {
                                        const isSelected = selectedId === session.id;
                                        const isOnlineSession = session.sessionType.toUpperCase() === "ONLINE";
                                        const sessionStatus = session.status.toUpperCase();
                                        return (
                                            <tr
                                                key={session.id}
                                                className={isSelected ? "doc-row-selected" : undefined}
                                            >
                                                <td className="doc-cell-date tabular-nums">
                                                    {session.sessionDate}
                                                </td>
                                                <td className="tabular-nums">
                                                    <div className="doc-time-cell">
                                                        <strong>{formatSessionTime(session.startTime)}</strong>
                                                        {session.delayMinutes && session.delayMinutes > 0 ? (
                                                            <span className="doc-delay-pill">
                                                                +{session.delayMinutes}m delay
                                                            </span>
                                                        ) : null}
                                                    </div>
                                                </td>
                                                <td className="optional-column">
                                                    <span className={`doc-mode-pill ${isOnlineSession ? "doc-mode-online" : "doc-mode-physical"}`}>
                                                        <AppIcon name={isOnlineSession ? "video" : "building"} size={13} />
                                                        <span>
                                                            {isOnlineSession ? "Online" : "In-Clinic"}
                                                            {!isOnlineSession && session.roomNumber
                                                                ? ` · ${formatRoomLabel(session.roomNumber)}`
                                                                : ""}
                                                        </span>
                                                    </span>
                                                </td>
                                                <td className="optional-column tabular-nums">
                                                    <span className="doc-capacity-pill">
                                                        {session.maxPatients} slots
                                                    </span>
                                                </td>
                                                <td>
                                                    <span className={`doc-badge ${statusBadgeTone(session.status)}`}>
                                                        {sessionStatus === "IN_PROGRESS" && (
                                                            <span className="doc-live-dot" aria-hidden="true" />
                                                        )}
                                                        <span>{formatStatusLabel(session.status)}</span>
                                                    </span>
                                                </td>
                                                <td>
                                                    <div className="doc-btn-group">
                                                        <button
                                                            type="button"
                                                            className={isSelected ? "doc-btn doc-btn-primary" : "doc-btn doc-btn-outline"}
                                                            aria-pressed={isSelected}
                                                            onClick={() => selectSession(session)}
                                                        >
                                                            <AppIcon name="appointments" size={14} />
                                                            <span>{isSelected ? "Viewing" : "View appointments"}</span>
                                                        </button>

                                                        {(sessionStatus === "SCHEDULED" || sessionStatus === "OPEN") && (
                                                            <button
                                                                type="button"
                                                                className="doc-btn doc-btn-teal"
                                                                disabled={busy}
                                                                onClick={() => runQueueAction(session.id, "/start")}
                                                            >
                                                                <AppIcon name="play" size={13} />
                                                                <span>Start session</span>
                                                            </button>
                                                        )}

                                                        {sessionStatus === "IN_PROGRESS" && (
                                                            confirmEndSessionId === session.id ? (
                                                                <>
                                                                    <button
                                                                        type="button"
                                                                        className="doc-btn doc-btn-danger"
                                                                        disabled={busy}
                                                                        onClick={() => {
                                                                            setConfirmEndSessionId(null);
                                                                            void runQueueAction(session.id, "/end");
                                                                        }}
                                                                    >
                                                                        Confirm end
                                                                    </button>
                                                                    <button
                                                                        type="button"
                                                                        className="doc-btn doc-btn-ghost"
                                                                        disabled={busy}
                                                                        onClick={() => setConfirmEndSessionId(null)}
                                                                    >
                                                                        Cancel
                                                                    </button>
                                                                </>
                                                            ) : (
                                                                <button
                                                                    type="button"
                                                                    className="doc-btn doc-btn-danger-outline"
                                                                    disabled={busy}
                                                                    onClick={() => setConfirmEndSessionId(session.id)}
                                                                >
                                                                    <AppIcon name="square" size={12} />
                                                                    <span>End session</span>
                                                                </button>
                                                            )
                                                        )}
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>

                        {confirmEndSessionId !== null && (
                            <div className="doc-alert doc-alert-warning" role="status">
                                <AppIcon name="alert-triangle" size={16} />
                                <span>
                                    Ending a session marks any remaining waiting patients
                                    {selectedId === confirmEndSessionId && waitingCountInSelected > 0
                                        ? ` (${waitingCountInSelected} still waiting)`
                                        : ""}
                                    {" "}as No-Show and closes the clinic session. Click{" "}
                                    <strong>Confirm end</strong> to proceed.
                                </span>
                            </div>
                        )}

                        {sessions.totalPages > 1 && (
                            <div className="doc-pagination">
                                <button
                                    type="button"
                                    className="doc-btn doc-btn-outline"
                                    disabled={sessionPage === 0}
                                    onClick={() => setSessionPage((prev) => Math.max(0, prev - 1))}
                                >
                                    <AppIcon name="arrow-left" size={14} />
                                    <span>Previous</span>
                                </button>
                                <span className="doc-pagination-info tabular-nums">
                                    Page <strong>{sessionPage + 1}</strong> of {sessions.totalPages} ({sessions.totalElements} sessions)
                                </span>
                                <button
                                    type="button"
                                    className="doc-btn doc-btn-outline"
                                    disabled={sessionPage + 1 >= sessions.totalPages}
                                    onClick={() => setSessionPage((prev) => prev + 1)}
                                >
                                    <span>Next</span>
                                    <AppIcon name="arrow-right" size={14} />
                                </button>
                            </div>
                        )}
                    </>
                )}
            </section>

            {/* Selected Session Queue & Appointments */}
            {selected && (
                <section className="doc-card" aria-labelledby="selected-session-heading">
                    <div className="doc-queue-bar">
                        <div className="doc-queue-info">
                            <span className="doc-card-kicker">Selected Session Queue</span>
                            <h3 id="selected-session-heading">
                                {selected.sessionDate} · {formatSessionTime(selected.startTime)} ·{" "}
                                {selected.sessionType.toUpperCase() === "ONLINE"
                                    ? "Online Video"
                                    : selected.roomNumber
                                        ? `In-Clinic (${formatRoomLabel(selected.roomNumber)})`
                                        : "In-Clinic"}
                            </h3>
                            <div className="doc-queue-chips">
                                <span className={`doc-badge ${statusBadgeTone(selected.status)}`}>
                                    {selected.status.toUpperCase() === "IN_PROGRESS" && (
                                        <span className="doc-live-dot" aria-hidden="true" />
                                    )}
                                    <span>{formatStatusLabel(selected.status)}</span>
                                </span>
                                {selected.status.toUpperCase() !== "SCHEDULED"
                                    && selected.status.toUpperCase() !== "OPEN" && (
                                    <span className="doc-meta-pill tabular-nums">
                                        Now serving:{" "}
                                        <strong>
                                            {selected.currentAppointmentNumber
                                                ? `#${selected.currentAppointmentNumber}`
                                                : "None yet"}
                                        </strong>
                                    </span>
                                )}
                                {appointments && (
                                    <span className="doc-meta-pill tabular-nums">
                                        Waiting: <strong>{waitingCountInSelected}</strong>
                                    </span>
                                )}
                            </div>
                        </div>

                        {selected.status.toUpperCase() === "IN_PROGRESS" && (
                            <div className="doc-queue-cta">
                                <button
                                    type="button"
                                    className="doc-btn doc-btn-primary doc-btn-lg"
                                    disabled={busy}
                                    onClick={() => runQueueAction(selected.id, "/call-next")}
                                >
                                    <AppIcon name="users" size={16} />
                                    <span>Call next patient</span>
                                </button>
                                {activeConsultationInSelected && (
                                    <span className="doc-queue-hint">
                                        Finish #{activeConsultationInSelected.appointmentNumber} ({activeConsultationInSelected.patientName ?? "current patient"}) before calling next
                                    </span>
                                )}
                            </div>
                        )}
                    </div>

                    {actionError && (
                        <div className="doc-alert doc-alert-warning" role="alert">
                            <AppIcon name="alert-triangle" size={16} />
                            <span>{actionError}</span>
                        </div>
                    )}

                    {loadingAppointments && (
                        <p className="doc-status-msg" role="status">Loading appointments...</p>
                    )}

                    {appointmentsError && (
                        <div className="doc-alert doc-alert-danger" role="alert">
                            <AppIcon name="alert-triangle" size={16} />
                            <span>{appointmentsError}</span>
                        </div>
                    )}

                    {appointments && appointments.content.length === 0 && (
                        <div className="doc-empty">
                            <AppIcon name="appointments" size={20} />
                            <p>No appointments are booked in this session yet.</p>
                        </div>
                    )}

                    {appointments && appointments.content.length > 0 && (
                        <>
                            <div className="doc-table-wrap">
                                <table className="doc-table">
                                    <caption className="sr-only">Appointments in the selected session</caption>
                                    <thead>
                                        <tr>
                                            <th scope="col">Token</th>
                                            <th scope="col">Patient &amp; Reason</th>
                                            <th scope="col" className="optional-column">Reference</th>
                                            <th scope="col">Status</th>
                                            <th scope="col" className="optional-column">Payment</th>
                                            <th scope="col">Actions</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {appointments.content.map((appointment) => {
                                            const isInConsult = appointment.status.toUpperCase() === "IN_CONSULTATION";
                                            const isConsultOpen = openConsultationId === appointment.id;
                                            return (
                                                <tr
                                                    key={appointment.id}
                                                    className={isConsultOpen ? "doc-row-selected" : undefined}
                                                >
                                                    <td>
                                                        <span className={`doc-token-pill tabular-nums ${isInConsult ? "doc-token-live" : ""}`}>
                                                            #{appointment.appointmentNumber}
                                                        </span>
                                                    </td>
                                                    <td>
                                                        <div className="doc-patient-cell">
                                                            <strong>{appointment.patientName ?? "Patient"}</strong>
                                                            <p className="doc-reason-text">
                                                                {appointment.reason || "No visit reason provided"}
                                                            </p>
                                                        </div>
                                                    </td>
                                                    <td className="optional-column">
                                                        <span
                                                            className="doc-ref-code"
                                                            title={appointment.bookingReference}
                                                        >
                                                            {shortBookingRef(appointment.bookingReference)}
                                                        </span>
                                                    </td>
                                                    <td>
                                                        <span className={`doc-badge ${statusBadgeTone(appointment.status)}`}>
                                                            {isInConsult && (
                                                                <span className="doc-live-dot" aria-hidden="true" />
                                                            )}
                                                            <span>{formatStatusLabel(appointment.status)}</span>
                                                        </span>
                                                    </td>
                                                    <td className="optional-column">
                                                        <span className={`doc-badge ${statusBadgeTone(appointment.paymentStatus)}`}>
                                                            {formatPaymentLabel(appointment.paymentStatus)}
                                                        </span>
                                                    </td>
                                                    <td>
                                                        <div className="doc-btn-group">
                                                            {selected.sessionType.toUpperCase() === "PHYSICAL"
                                                                && appointment.status.toUpperCase() === "BOOKED"
                                                                && selected.status.toUpperCase() !== "COMPLETED"
                                                                && selected.status.toUpperCase() !== "CANCELLED" && (
                                                                <button
                                                                    type="button"
                                                                    className="doc-btn doc-btn-outline"
                                                                    disabled={busy}
                                                                    onClick={() => runQueueAction(
                                                                        selected.id,
                                                                        `/appointments/${appointment.id}/arrive`,
                                                                    )}
                                                                >
                                                                    <AppIcon name="badge-check" size={14} />
                                                                    <span>Mark arrived</span>
                                                                </button>
                                                            )}

                                                            {CONSULTED_STATUSES.includes(appointment.status.toUpperCase()) && (
                                                                <button
                                                                    type="button"
                                                                    className={isConsultOpen ? "doc-btn doc-btn-primary" : "doc-btn doc-btn-outline"}
                                                                    aria-pressed={isConsultOpen}
                                                                    onClick={() => setOpenConsultationId(
                                                                        isConsultOpen ? null : appointment.id,
                                                                    )}
                                                                >
                                                                    <AppIcon name="file-text" size={14} />
                                                                    <span>{isConsultOpen ? "Hide notes" : "Consultation"}</span>
                                                                </button>
                                                            )}

                                                            {isCurrentPatient(appointment, selected) && (
                                                                <button
                                                                    type="button"
                                                                    className="doc-btn doc-btn-teal"
                                                                    disabled={busy}
                                                                    onClick={() => runQueueAction(
                                                                        selected.id,
                                                                        `/appointments/${appointment.id}/complete`,
                                                                    )}
                                                                >
                                                                    <AppIcon name="check-circle" size={14} />
                                                                    <span>Complete</span>
                                                                </button>
                                                            )}

                                                            {canMarkNoShow(appointment, selected) && (
                                                                <button
                                                                    type="button"
                                                                    className="doc-btn doc-btn-danger-outline"
                                                                    disabled={busy}
                                                                    onClick={() => runQueueAction(
                                                                        selected.id,
                                                                        `/appointments/${appointment.id}/no-show`,
                                                                    )}
                                                                >
                                                                    <span>No-show</span>
                                                                </button>
                                                            )}
                                                        </div>
                                                    </td>
                                                </tr>
                                            );
                                        })}
                                    </tbody>
                                </table>
                            </div>

                            {appointments.totalElements > appointments.content.length && (
                                <p className="doc-table-foot tabular-nums">
                                    Showing {appointments.content.length} of {appointments.totalElements} appointments.
                                </p>
                            )}
                        </>
                    )}

                    {openConsultationId !== null && (() => {
                        const appointment = appointments?.content.find((a) => a.id === openConsultationId);
                        if (!appointment) return null;
                        return (
                            <ConsultationPanel
                                key={appointment.id}
                                sessionId={selected.id}
                                appointmentId={appointment.id}
                                isOnline={selected.sessionType.toUpperCase() === "ONLINE"}
                                canSendMessages={appointment.status.toUpperCase() === "IN_CONSULTATION"}
                                patientName={appointment.patientName}
                                patientReason={appointment.reason}
                                onClose={() => setOpenConsultationId(null)}
                            />
                        );
                    })()}
                </section>
            )}
        </div>
    );
}
