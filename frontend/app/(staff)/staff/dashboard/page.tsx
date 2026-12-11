"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import AppIcon from "@/components/common/AppIcon";
import PageHeader from "@/components/common/PageHeader";
import StatCard from "@/components/common/StatCard";
import {
    extractManagerApiError,
    getDailyRevenueReport,
    initialNowServingBySessionId,
    listReceptionAppointments,
    listSessions,
    type ManagerDailyRevenueReport,
    type ManagerReceptionAppointment,
    type ManagerSession,
    type ManagerSessionStatus,
} from "@/lib/manager-api";
import { subscribeSessionQueue } from "@/lib/realtime-client";

function getColomboToday(): string {
    return new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Colombo",
    }).format(new Date());
}

function formatTimeShort(value: string): string {
    return value.length >= 5 ? value.slice(0, 5) : value;
}

function formatLkr(amount: number): string {
    return `LKR ${amount.toLocaleString("en-LK", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })}`;
}

export default function StaffDashboardPage() {
    const router = useRouter();
    const [refreshKey, setRefreshKey] = useState(0);
    const [loading, setLoading] = useState(true);
    const [errorMessage, setErrorMessage] = useState("");
    const [todayDate, setTodayDate] = useState(getColomboToday);

    const [sessions, setSessions] = useState<ManagerSession[]>([]);
    const [nowServingBySessionId, setNowServingBySessionId] = useState<Record<number, number>>({});
    const [appointments, setAppointments] = useState<ManagerReceptionAppointment[]>([]);
    const [totalAppointmentsCount, setTotalAppointmentsCount] = useState(0);
    const [revenueReport, setRevenueReport] = useState<ManagerDailyRevenueReport | null>(null);

    const refreshDashboard = useCallback(() => {
        setLoading(true);
        setErrorMessage("");
        setTodayDate(getColomboToday());
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;

        void Promise.all([
            listSessions({ page: 0, size: 100, date: todayDate }),
            listReceptionAppointments({ page: 0, size: 100, date: todayDate }),
            getDailyRevenueReport({ fromDate: todayDate, toDate: todayDate }),
        ])
            .then(([sessionsPage, appointmentsPage, revenue]) => {
                if (!activeRequest) {
                    return;
                }
                setErrorMessage("");
                setSessions(sessionsPage.content);
                setNowServingBySessionId(initialNowServingBySessionId(sessionsPage.content));
                setAppointments(appointmentsPage.content);
                setTotalAppointmentsCount(appointmentsPage.totalElements);
                setRevenueReport(revenue);
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Unable to load live clinic operations for today.",
                );
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                    return;
                }
                setErrorMessage(info.message);
            })
            .finally(() => {
                if (activeRequest) {
                    setLoading(false);
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [refreshKey, router, todayDate]);

    const activeSessions = sessions.filter((session) => session.status !== "CANCELLED");
    const activeSessionIdsKey = activeSessions
        .map((session) => session.id)
        .sort((a, b) => a - b)
        .join(",");

    useEffect(() => {
        if (!activeSessionIdsKey) {
            return;
        }
        const sessionIds = activeSessionIdsKey.split(",").map(Number);
        const cleanups = sessionIds.map((sessionId) =>
            subscribeSessionQueue(sessionId, (payload) => {
                if (typeof payload.currentAppointmentNumber === "number" && payload.currentAppointmentNumber > 0) {
                    setNowServingBySessionId((prev) => ({
                        ...prev,
                        [payload.sessionId]: payload.currentAppointmentNumber!,
                    }));
                }
                setSessions((prev) =>
                    prev.map((session) =>
                        session.id === payload.sessionId
                            ? {
                                ...session,
                                status: (payload.sessionStatus as ManagerSessionStatus) || session.status,
                                delayMinutes:
                                    typeof payload.delayMinutes === "number"
                                        ? payload.delayMinutes
                                        : session.delayMinutes,
                            }
                            : session,
                    ),
                );
                if (payload.updatedAppointmentId && payload.updatedAppointmentStatus) {
                    setAppointments((prev) =>
                        prev.map((item) =>
                            item.appointmentId === payload.updatedAppointmentId
                                ? {
                                    ...item,
                                    status: payload.updatedAppointmentStatus as ManagerReceptionAppointment["status"],
                                }
                                : item,
                        ),
                    );
                }
            }),
        );
        return () => {
            cleanups.forEach((cleanup) => cleanup());
        };
    }, [activeSessionIdsKey]);
    const awaitingArrivalCount = appointments.filter((item) => item.status === "BOOKED").length;
    const checkedInCount = appointments.filter(
        (item) => item.status === "ARRIVED" || item.status === "IN_CONSULTATION",
    ).length;

    return (
        <>
            <PageHeader
                title="Manager Operations Dashboard"
                description={`Live clinic snapshot for ${todayDate} (Asia/Colombo) with aggregate metrics only.`}
            />

            {errorMessage && (
                <div className="content-panel staff-list-error" role="alert">
                    <p>{errorMessage}</p>
                    <button type="button" className="booking-button" onClick={refreshDashboard}>
                        Retry
                    </button>
                </div>
            )}

            <div className="stats-grid">
                <StatCard
                    title="Today's Sessions"
                    value={loading ? "…" : activeSessions.length}
                    description={`${sessions.filter((s) => s.delayMinutes > 0).length} delayed today`}
                    icon="clock"
                />
                <StatCard
                    title="Today's Appointments"
                    value={loading ? "…" : totalAppointmentsCount}
                    description={`${awaitingArrivalCount} awaiting arrival`}
                    icon="appointments"
                />
                <StatCard
                    title="Checked In / Active"
                    value={loading ? "…" : checkedInCount}
                    description="Arrived or in consultation"
                    icon="badge-check"
                />
                <StatCard
                    title="Today's Revenue"
                    value={loading ? "…" : formatLkr(revenueReport?.totalRevenue ?? 0)}
                    description={`${revenueReport?.totalPaidAppointments ?? 0} paid appointments`}
                    icon="wallet"
                />
            </div>

            <section className="content-panel booking-panel" aria-labelledby="manager-quick-actions">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-quick-actions">Quick operations</h3>
                        <p className="text-sm text-slate-500">
                            Jump directly to room setup, doctor linking, session scheduling, reception, or reports.
                        </p>
                    </div>
                    <button
                        type="button"
                        className="booking-button"
                        onClick={refreshDashboard}
                        disabled={loading}
                    >
                        {loading ? "Refreshing..." : "Refresh metrics"}
                    </button>
                </div>

                <div className="flex flex-wrap gap-3">
                    <Link href="/staff/appointments" className="primary-button">
                        <AppIcon name="reception" size={15} />
                        <span>Open Reception Queue</span>
                    </Link>
                    <Link href="/staff/sessions" className="secondary-button">
                        <AppIcon name="calendar-clock" size={15} />
                        <span>Manage Sessions</span>
                    </Link>
                    <Link href="/staff/doctors" className="secondary-button">
                        <AppIcon name="doctors" size={15} />
                        <span>Manage Doctors</span>
                    </Link>
                    <Link href="/staff/rooms" className="secondary-button">
                        <AppIcon name="rooms" size={15} />
                        <span>Manage Rooms</span>
                    </Link>
                    <Link href="/staff/reports" className="secondary-button">
                        <AppIcon name="reports" size={15} />
                        <span>View Reports</span>
                    </Link>
                </div>
            </section>

            <section className="content-panel booking-panel" aria-labelledby="today-sessions-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="today-sessions-heading">Today&apos;s clinic sessions ({todayDate})</h3>
                        <p className="text-sm text-slate-500">
                            Non-cancelled schedule overview without patient or clinical details.
                        </p>
                    </div>
                    <Link href="/staff/sessions" className="booking-button">
                        View all sessions
                    </Link>
                </div>

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading today&apos;s clinic schedule...
                    </p>
                )}

                {!loading && !errorMessage && activeSessions.length === 0 && (
                    <p className="booking-empty">
                        No active clinic sessions are scheduled for {todayDate}.
                    </p>
                )}

                {!loading && activeSessions.length > 0 && (
                    <div className="staff-table-scroll">
                        <table className="staff-table">
                            <caption className="staff-table-caption">
                                Today&apos;s clinic sessions summary
                            </caption>
                            <thead>
                                <tr>
                                    <th scope="col">Doctor</th>
                                    <th scope="col">Time</th>
                                    <th scope="col">Mode / Room</th>
                                    <th scope="col">Booked</th>
                                    <th scope="col">Now Serving</th>
                                    <th scope="col">Status</th>
                                </tr>
                            </thead>
                            <tbody>
                                {activeSessions.slice(0, 8).map((session) => {
                                    const nowServing = nowServingBySessionId[session.id];
                                    return (
                                    <tr key={session.id}>
                                        <td data-label="Doctor">
                                            <div className="font-semibold">{session.doctorName}</div>
                                            <div className="text-xs text-slate-500">
                                                {session.specialisationName}
                                            </div>
                                        </td>
                                        <td data-label="Time">
                                            {formatTimeShort(session.startTime)} –{" "}
                                            {formatTimeShort(session.endTime)}
                                        </td>
                                        <td data-label="Mode / Room">
                                            <span className={`doc-mode-pill ${session.sessionType === "ONLINE" ? "doc-mode-online" : "doc-mode-physical"}`}>
                                                <AppIcon name={session.sessionType === "ONLINE" ? "video" : "building"} size={13} />
                                                <span>
                                                    {session.sessionType === "ONLINE"
                                                        ? "Online"
                                                        : session.roomNumber
                                                            ? `In-Clinic · ${session.roomNumber}`
                                                            : "In-Clinic"}
                                                </span>
                                            </span>
                                        </td>
                                        <td data-label="Booked">
                                            {session.bookedCount} / {session.maxPatients}
                                        </td>
                                        <td data-label="Now Serving">
                                            {nowServing
                                                ? `#${nowServing}`
                                                : session.status === "IN_PROGRESS"
                                                    ? "Waiting"
                                                    : "—"}
                                        </td>
                                        <td data-label="Status">
                                            <div className="flex flex-wrap gap-1">
                                                <span className="booking-status">{session.status}</span>
                                                {session.delayMinutes > 0 && (
                                                    <span className="booking-status !bg-amber-50 !text-amber-700">
                                                        +{session.delayMinutes}m delay
                                                    </span>
                                                )}
                                            </div>
                                        </td>
                                    </tr>
                                    );
                                })}
                            </tbody>
                        </table>
                    </div>
                )}
            </section>
        </>
    );
}
