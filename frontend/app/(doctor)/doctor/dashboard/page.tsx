"use client";

import AppIcon from "@/components/common/AppIcon";
import PageHeader from "@/components/common/PageHeader";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import { clinicDate, summarizeSessions, type DoctorDashboardSummary } from "@/lib/doctor-dashboard";
import type { DoctorSession, PageResponse } from "@/lib/doctor-schedule";
import { formatRoomLabel, formatSessionTime } from "@/lib/public-discovery";
import Link from "next/link";
import { useEffect, useState } from "react";

function formatSessionStatus(status: string): string {
    switch (status.toUpperCase()) {
        case "IN_PROGRESS":
            return "In Progress";
        case "SCHEDULED":
            return "Scheduled";
        case "OPEN":
            return "Open";
        case "COMPLETED":
            return "Completed";
        case "CANCELLED":
            return "Cancelled";
        default:
            return status.replace(/_/g, " ");
    }
}

function sessionBadgeTone(status: string): string {
    switch (status.toUpperCase()) {
        case "IN_PROGRESS":
            return "doc-badge-live";
        case "COMPLETED":
            return "doc-badge-success";
        case "CANCELLED":
            return "doc-badge-danger";
        default:
            return "doc-badge-navy";
    }
}

export default function DoctorDashboardPage() {
    const [summary, setSummary] = useState<DoctorDashboardSummary | null>(null);
    const [error, setError] = useState("");

    useEffect(() => {
        let cancelled = false;
        apiGet<PageResponse<DoctorSession>>("/doctor/sessions")
            .then((data) => {
                if (!cancelled) {
                    setSummary(summarizeSessions(data, clinicDate(new Date())));
                }
            })
            .catch((err: unknown) => {
                if (!cancelled) {
                    setError(err instanceof Error ? err.message : "Could not load your schedule");
                }
            });
        return () => {
            cancelled = true;
        };
    }, []);

    return (
        <div className="doc-workspace">
            <PageHeader
                title="Doctor Dashboard"
                description="Overview of your assigned clinical sessions, today's queue schedule, and completed consultations."
            />

            {error && (
                <div className="doc-alert doc-alert-danger" role="alert">
                    <AppIcon name="alert-triangle" size={16} />
                    <span>{error}</span>
                </div>
            )}

            {!summary && !error && (
                <p className="doc-status-msg" role="status">Loading your schedule...</p>
            )}

            {summary && (
                <>
                    <div className="stats-grid">
                        <StatCard
                            title="Assigned Sessions"
                            value={summary.assigned}
                            description="Sessions assigned to you"
                            icon="calendar"
                        />
                        <StatCard
                            title="Today's Sessions"
                            value={summary.today.length}
                            description="Scheduled for today (Colombo time)"
                            icon="clock"
                        />
                        <StatCard
                            title="Upcoming"
                            value={summary.upcoming}
                            description="Scheduled from today onwards"
                            icon="calendar-clock"
                        />
                        <StatCard
                            title="Completed"
                            value={summary.completed}
                            description="Sessions marked completed"
                            icon="check-circle"
                        />
                    </div>

                    {summary.partial && (
                        <p className="doc-status-msg">
                            Counts use the first page of your sessions only.
                        </p>
                    )}

                    <section className="doc-card" aria-labelledby="doctor-today-heading">
                        <div className="doc-card-head">
                            <div>
                                <span className="doc-card-kicker">Asia/Colombo Clinic Time</span>
                                <h3 id="doctor-today-heading">Today&apos;s Schedule</h3>
                            </div>
                            <Link href="/doctor/appointments" className="doc-btn doc-btn-outline">
                                <AppIcon name="appointments" size={14} />
                                <span>All appointments</span>
                            </Link>
                        </div>

                        {summary.today.length === 0 ? (
                            <div className="doc-empty">
                                <AppIcon name="calendar" size={20} />
                                <p>You have no sessions scheduled for today.</p>
                            </div>
                        ) : (
                            <div className="doc-table-wrap">
                                <table className="doc-table">
                                    <thead>
                                        <tr>
                                            <th scope="col">Start Time</th>
                                            <th scope="col">Mode &amp; Room</th>
                                            <th scope="col">Capacity</th>
                                            <th scope="col">Status</th>
                                            <th scope="col">Actions</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {summary.today.map((session) => {
                                            const isOnline = session.sessionType.toUpperCase() === "ONLINE";
                                            const isLive = session.status.toUpperCase() === "IN_PROGRESS";
                                            return (
                                                <tr key={session.id}>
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
                                                    <td>
                                                        <span className={`doc-mode-pill ${isOnline ? "doc-mode-online" : "doc-mode-physical"}`}>
                                                            <AppIcon name={isOnline ? "video" : "building"} size={13} />
                                                            <span>
                                                                {isOnline ? "Online" : "In-Clinic"}
                                                                {!isOnline && session.roomNumber
                                                                    ? ` · ${formatRoomLabel(session.roomNumber)}`
                                                                    : ""}
                                                            </span>
                                                        </span>
                                                    </td>
                                                    <td className="tabular-nums">
                                                        <span className="doc-capacity-pill">
                                                            {session.maxPatients} slots
                                                        </span>
                                                    </td>
                                                    <td>
                                                        <span className={`doc-badge ${sessionBadgeTone(session.status)}`}>
                                                            {isLive && <span className="doc-live-dot" aria-hidden="true" />}
                                                            <span>{formatSessionStatus(session.status)}</span>
                                                        </span>
                                                    </td>
                                                    <td>
                                                        <Link
                                                            href={`/doctor/appointments?sessionId=${session.id}`}
                                                            className="doc-btn doc-btn-primary"
                                                        >
                                                            <AppIcon name="appointments" size={14} />
                                                            <span>View appointments</span>
                                                        </Link>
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
            )}
        </div>
    );
}
