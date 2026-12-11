"use client";

import PageHeader from "@/components/common/PageHeader";
import ConsultationPanel from "@/components/doctor/ConsultationPanel";
import { apiGet, apiPost } from "@/lib/api";
import {
    type DoctorAppointment,
    type DoctorSession,
    type PageResponse,
} from "@/lib/doctor-schedule";
import { subscribeSessionQueue } from "@/lib/realtime-client";
import { useCallback, useEffect, useRef, useState } from "react";

// Appointments that have been called, so a consultation exists for them.
const CONSULTED_STATUSES = ["IN_CONSULTATION", "COMPLETED", "NO_SHOW"];

function errorMessage(err: unknown, fallback: string): string {
    return err instanceof Error ? err.message : fallback;
}

export default function DoctorAppointmentsPage() {
    const [sessions, setSessions] = useState<PageResponse<DoctorSession> | null>(null);
    const [sessionsError, setSessionsError] = useState("");
    const [selectedId, setSelectedId] = useState<number | null>(null);
    const [appointments, setAppointments] = useState<PageResponse<DoctorAppointment> | null>(null);
    const [appointmentsError, setAppointmentsError] = useState("");
    const [loadingAppointments, setLoadingAppointments] = useState(false);
    const [actionError, setActionError] = useState("");
    const [busy, setBusy] = useState(false);
    const [openConsultationId, setOpenConsultationId] = useState<number | null>(null);
    // The session the doctor has selected now. A slow refresh for another session must not overwrite the list.
    const selectedIdRef = useRef<number | null>(null);

    const selected = sessions?.content.find((session) => session.id === selectedId) ?? null;

    useEffect(() => {
        let cancelled = false;
        apiGet<PageResponse<DoctorSession>>("/doctor/sessions")
            .then((data) => {
                if (!cancelled) setSessions(data);
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setSessionsError(errorMessage(err, "Could not load sessions"));
                }
            });
        return () => {
            cancelled = true;
        };
    }, []);

    // Reloads the session list and the selected session's appointments after a queue action.
    const refreshAfterAction = useCallback(async (sessionId: number) => {
        const [sessionData, appointmentData] = await Promise.all([
            apiGet<PageResponse<DoctorSession>>("/doctor/sessions"),
            apiGet<PageResponse<DoctorAppointment>>(`/doctor/sessions/${sessionId}/appointments`),
        ]);
        setSessions(sessionData);
        if (selectedIdRef.current === sessionId) {
            setAppointments(appointmentData);
        }
    }, []);

    useEffect(() => {
        if (selectedId === null) return;
        let cancelled = false;
        apiGet<PageResponse<DoctorAppointment>>(`/doctor/sessions/${selectedId}/appointments`)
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

    // A patient can be completed or marked no-show only when they are the one being called now.
    function isCurrentPatient(appointment: DoctorAppointment, session: DoctorSession): boolean {
        return appointment.status.toUpperCase() === "IN_CONSULTATION"
            && appointment.appointmentNumber === session.currentAppointmentNumber;
    }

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
                                    <th scope="col" className="optional-column">Type</th>
                                    <th scope="col" className="optional-column">Capacity</th>
                                    <th scope="col">Status</th>
                                    <th scope="col">Actions</th>
                                </tr>
                            </thead>
                            <tbody>
                                {sessions.content.map((session) => (
                                    <tr key={session.id}>
                                        <td>{session.sessionDate}</td>
                                        <td>{session.startTime}</td>
                                        <td className="optional-column">{session.sessionType}</td>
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
                                                <button
                                                    type="button"
                                                    disabled={busy}
                                                    onClick={() => runQueueAction(session.id, "/end")}
                                                >
                                                    End session
                                                </button>
                                            )}
                                            </div>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                        </div>
                        {sessions.totalElements > sessions.content.length && (
                            <p style={{ color: "#64748b", fontSize: "14px" }}>
                                Showing {sessions.content.length} of {sessions.totalElements} sessions.
                            </p>
                        )}
                    </>
                )}
            </div>

            {selected && (
                <div className="content-panel">
                    <h3>
                        Appointments on {selected.sessionDate} at {selected.startTime}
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
                                                    <>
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
                                                    </>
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
                            />
                        );
                    })()}
                </div>
            )}
        </>
    );
}
