"use client";

import PageHeader from "@/components/common/PageHeader";
import ConsultationPanel from "@/components/doctor/ConsultationPanel";
import { apiGet, apiPost } from "@/lib/api";
import {
    DOCTOR_APPOINTMENT_PAGE_SIZE,
    type DoctorAppointment,
    type DoctorSession,
    type PageResponse,
} from "@/lib/doctor-schedule";
import { formatRoomLabel } from "@/lib/public-discovery";
import { subscribeSessionQueue } from "@/lib/realtime-client";
import { useCallback, useEffect, useRef, useState } from "react";

const SESSION_PAGE_SIZE = 20;

// Appointments that have an active or completed consultation record.
const CONSULTED_STATUSES = ["IN_CONSULTATION", "COMPLETED"];

function errorMessage(err: unknown, fallback: string): string {
    return err instanceof Error ? err.message : fallback;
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

    const waitingCountInSelected = selected && appointments
        ? appointments.content.filter((a) => {
            const st = a.status.toUpperCase();
            return st === "BOOKED" || st === "ARRIVED";
        }).length
        : 0;

    return (
        <>
            <PageHeader
                title="Appointments"
                description="Your sessions, the queue and the appointments booked into them."
            />

            <div className="content-panel">
                <h3>My Sessions</h3>

                {sessionsError && <p role="alert" style={{ color: "#b91c1c" }}>{sessionsError}</p>}
                {!sessions && !sessionsError && <p role="status">Loading sessions...</p>}

                {sessions && sessions.content.length === 0 && (
                    <p style={{ color: "#64748b" }}>No sessions are assigned to you yet.</p>
                )}

                {sessions && sessions.content.length > 0 && (
                    <>
                        <div className="table-scroll">
                        <table>
                            <caption>Sessions assigned to you</caption>
                            <thead>
                                <tr>
                                    <th scope="col">Date</th>
                                    <th scope="col">Start</th>
                                    <th scope="col" className="optional-column">Type / Room</th>
                                    <th scope="col" className="optional-column">Capacity</th>
                                    <th scope="col">Status</th>
                                    <th scope="col">Actions</th>
                                </tr>
                            </thead>
                            <tbody>
                                {sessions.content.map((session) => (
                                    <tr key={session.id}>
                                        <td>{session.sessionDate}</td>
                                        <td>
                                            {session.startTime}
                                            {session.delayMinutes && session.delayMinutes > 0
                                                ? ` (+${session.delayMinutes}m)`
                                                : ""}
                                        </td>
                                        <td className="optional-column">
                                            {session.sessionType}
                                            {session.roomNumber ? ` · ${formatRoomLabel(session.roomNumber)}` : ""}
                                        </td>
                                        <td className="optional-column">{session.maxPatients}</td>
                                        <td>{session.status}</td>
                                        <td>
                                            <div className="row-actions">
                                            <button
                                                type="button"
                                                aria-pressed={selectedId === session.id}
                                                onClick={() => selectSession(session)}
                                            >
                                                View appointments
                                            </button>
                                            {(session.status.toUpperCase() === "SCHEDULED" || session.status.toUpperCase() === "OPEN") && (
                                                <button
                                                    type="button"
                                                    disabled={busy}
                                                    onClick={() => runQueueAction(session.id, "/start")}
                                                >
                                                    Start session
                                                </button>
                                            )}
                                            {session.status.toUpperCase() === "IN_PROGRESS" && (
                                                confirmEndSessionId === session.id ? (
                                                    <>
                                                        <button
                                                            type="button"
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
                                                            disabled={busy}
                                                            onClick={() => setConfirmEndSessionId(null)}
                                                        >
                                                            Cancel
                                                        </button>
                                                    </>
                                                ) : (
                                                    <button
                                                        type="button"
                                                        disabled={busy}
                                                        onClick={() => setConfirmEndSessionId(session.id)}
                                                    >
                                                        End session
                                                    </button>
                                                )
                                            )}
                                            </div>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                        </div>
                        {confirmEndSessionId !== null && (
                            <p role="status" style={{ color: "#92400e", fontSize: "14px", marginTop: "8px" }}>
                                Ending a session marks any remaining waiting patients
                                {selectedId === confirmEndSessionId && waitingCountInSelected > 0
                                    ? ` (${waitingCountInSelected} still waiting)`
                                    : ""}
                                {" "}as NO_SHOW and closes the clinic session. Click &ldquo;Confirm end&rdquo; to proceed.
                            </p>
                        )}
                        {sessions.totalPages > 1 && (
                            <div className="row-actions" style={{ marginTop: "12px", alignItems: "center" }}>
                                <button
                                    type="button"
                                    disabled={sessionPage === 0}
                                    onClick={() => setSessionPage((prev) => Math.max(0, prev - 1))}
                                >
                                    Previous
                                </button>
                                <span style={{ color: "#64748b", fontSize: "14px" }}>
                                    Page {sessionPage + 1} of {sessions.totalPages} ({sessions.totalElements} sessions)
                                </span>
                                <button
                                    type="button"
                                    disabled={sessionPage + 1 >= sessions.totalPages}
                                    onClick={() => setSessionPage((prev) => prev + 1)}
                                >
                                    Next
                                </button>
                            </div>
                        )}
                    </>
                )}
            </div>

            {selected && (
                <div className="content-panel">
                    <h3>
                        Appointments on {selected.sessionDate} at {selected.startTime} ·{" "}
                        {selected.sessionType.toUpperCase() === "ONLINE" ? "Online" : "In-Clinic"}
                    </h3>
                    <p style={{ color: "#64748b" }}>
                        Session status: {selected.status}
                        {selected.status.toUpperCase() !== "SCHEDULED" && selected.status.toUpperCase() !== "OPEN" && (
                            <> · Current number: {selected.currentAppointmentNumber || "none yet"}</>
                        )}
                    </p>

                    {selected.status.toUpperCase() === "IN_PROGRESS" && (
                        <button
                            type="button"
                            disabled={busy}
                            onClick={() => runQueueAction(selected.id, "/call-next")}
                        >
                            Call next patient
                        </button>
                    )}

                    {actionError && <p role="alert" style={{ color: "#b91c1c" }}>{actionError}</p>}
                    {loadingAppointments && <p role="status">Loading appointments...</p>}
                    {appointmentsError && (
                        <p role="alert" style={{ color: "#b91c1c" }}>{appointmentsError}</p>
                    )}

                    {appointments && appointments.content.length === 0 && (
                        <p style={{ color: "#64748b" }}>No appointments are booked in this session.</p>
                    )}

                    {appointments && appointments.content.length > 0 && (
                        <>
                            <div className="table-scroll">
                            <table>
                                <caption>Appointments in the selected session</caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Number</th>
                                        <th scope="col">Patient</th>
                                        <th scope="col" className="optional-column">Reason for visit</th>
                                        <th scope="col" className="optional-column">Booking reference</th>
                                        <th scope="col">Status</th>
                                        <th scope="col" className="optional-column">Payment</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {appointments.content.map((appointment) => (
                                        <tr key={appointment.id}>
                                            <td>{appointment.appointmentNumber}</td>
                                            <td>{appointment.patientName ?? "Patient"}</td>
                                            <td className="optional-column">{appointment.reason || "—"}</td>
                                            <td className="optional-column">{appointment.bookingReference}</td>
                                            <td>{appointment.status}</td>
                                            <td className="optional-column">{appointment.paymentStatus}</td>
                                            <td>
                                                <div className="row-actions">
                                                {selected.sessionType.toUpperCase() === "PHYSICAL"
                                                    && appointment.status.toUpperCase() === "BOOKED"
                                                    && selected.status.toUpperCase() !== "COMPLETED"
                                                    && selected.status.toUpperCase() !== "CANCELLED" && (
                                                    <button
                                                        type="button"
                                                        disabled={busy}
                                                        onClick={() => runQueueAction(
                                                            selected.id,
                                                            `/appointments/${appointment.id}/arrive`,
                                                        )}
                                                    >
                                                        Mark arrived
                                                    </button>
                                                )}
                                                {CONSULTED_STATUSES.includes(appointment.status.toUpperCase()) && (
                                                    <button
                                                        type="button"
                                                        aria-pressed={openConsultationId === appointment.id}
                                                        onClick={() => setOpenConsultationId(
                                                            openConsultationId === appointment.id
                                                                ? null
                                                                : appointment.id,
                                                        )}
                                                    >
                                                        Consultation
                                                    </button>
                                                )}
                                                {isCurrentPatient(appointment, selected) && (
                                                    <button
                                                        type="button"
                                                        disabled={busy}
                                                        onClick={() => runQueueAction(
                                                            selected.id,
                                                            `/appointments/${appointment.id}/complete`,
                                                        )}
                                                    >
                                                        Complete
                                                    </button>
                                                )}
                                                {canMarkNoShow(appointment, selected) && (
                                                    <button
                                                        type="button"
                                                        disabled={busy}
                                                        onClick={() => runQueueAction(
                                                            selected.id,
                                                            `/appointments/${appointment.id}/no-show`,
                                                        )}
                                                    >
                                                        No-show
                                                    </button>
                                                )}
                                                </div>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                            </div>
                            {appointments.totalElements > appointments.content.length && (
                                <p style={{ color: "#64748b", fontSize: "14px" }}>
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
                            />
                        );
                    })()}
                </div>
            )}
        </>
    );
}
