"use client";

import PageHeader from "@/components/common/PageHeader";
import { apiGet } from "@/lib/api";
import {
    type DoctorAppointment,
    type DoctorSession,
    type PageResponse,
} from "@/lib/doctor-schedule";
import { useEffect, useState } from "react";

export default function DoctorAppointmentsPage() {
    const [sessions, setSessions] = useState<PageResponse<DoctorSession> | null>(null);
    const [sessionsError, setSessionsError] = useState("");
    const [selected, setSelected] = useState<DoctorSession | null>(null);
    const [appointments, setAppointments] = useState<PageResponse<DoctorAppointment> | null>(null);
    const [appointmentsError, setAppointmentsError] = useState("");
    const [loadingAppointments, setLoadingAppointments] = useState(false);

    useEffect(() => {
        let cancelled = false;
        apiGet<PageResponse<DoctorSession>>("/doctor/sessions")
            .then((data) => {
                if (!cancelled) setSessions(data);
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setSessionsError(err instanceof Error ? err.message : "Could not load sessions");
                }
            });
        return () => {
            cancelled = true;
        };
    }, []);

    function selectSession(session: DoctorSession) {
        setSelected(session);
        setAppointments(null);
        setAppointmentsError("");
        setLoadingAppointments(true);
    }

    useEffect(() => {
        if (!selected) return;
        let cancelled = false;
        apiGet<PageResponse<DoctorAppointment>>(`/doctor/sessions/${selected.id}/appointments`)
            .then((data) => {
                if (!cancelled) setAppointments(data);
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setAppointmentsError(
                        err instanceof Error ? err.message : "Could not load appointments",
                    );
                }
            })
            .finally(() => {
                if (!cancelled) setLoadingAppointments(false);
            });
        return () => {
            cancelled = true;
        };
    }, [selected]);

    return (
        <>
            <PageHeader
                title="Appointments"
                description="Your sessions and the appointments booked into them."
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
                        <table>
                            <caption>Sessions assigned to you</caption>
                            <thead>
                                <tr>
                                    <th scope="col">Date</th>
                                    <th scope="col">Start</th>
                                    <th scope="col">Type</th>
                                    <th scope="col">Capacity</th>
                                    <th scope="col">Status</th>
                                    <th scope="col">Action</th>
                                </tr>
                            </thead>
                            <tbody>
                                {sessions.content.map((session) => (
                                    <tr key={session.id}>
                                        <td>{session.sessionDate}</td>
                                        <td>{session.startTime}</td>
                                        <td>{session.sessionType}</td>
                                        <td>{session.maxPatients}</td>
                                        <td>{session.status}</td>
                                        <td>
                                            <button
                                                type="button"
                                                aria-pressed={selected?.id === session.id}
                                                onClick={() => selectSession(session)}
                                            >
                                                View appointments
                                            </button>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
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

                    {loadingAppointments && <p role="status">Loading appointments...</p>}
                    {appointmentsError && (
                        <p role="alert" style={{ color: "#b91c1c" }}>{appointmentsError}</p>
                    )}

                    {appointments && appointments.content.length === 0 && (
                        <p style={{ color: "#64748b" }}>No appointments are booked in this session.</p>
                    )}

                    {appointments && appointments.content.length > 0 && (
                        <>
                            <table>
                                <caption>Appointments in the selected session</caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Number</th>
                                        <th scope="col">Booking reference</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Payment</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {appointments.content.map((appointment) => (
                                        <tr key={appointment.id}>
                                            <td>{appointment.appointmentNumber}</td>
                                            <td>{appointment.bookingReference}</td>
                                            <td>{appointment.status}</td>
                                            <td>{appointment.paymentStatus}</td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                            {appointments.totalElements > appointments.content.length && (
                                <p style={{ color: "#64748b", fontSize: "14px" }}>
                                    Showing {appointments.content.length} of {appointments.totalElements} appointments.
                                </p>
                            )}
                        </>
                    )}
                </div>
            )}
        </>
    );
}
