"use client";

import PageHeader from "@/components/common/PageHeader";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import { clinicDate, summarizeSessions, type DoctorDashboardSummary } from "@/lib/doctor-dashboard";
import type { DoctorSession, PageResponse } from "@/lib/doctor-schedule";
import Link from "next/link";
import { useEffect, useState } from "react";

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
        <>
            <PageHeader
                title="Doctor Dashboard"
                description="Your assigned sessions and today's schedule."
            />

            {error && <p role="alert" style={{ color: "#b91c1c" }}>{error}</p>}
            {!summary && !error && <p role="status">Loading your schedule...</p>}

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
                        <p style={{ color: "#64748b", fontSize: "14px" }}>
                            Counts use the first page of your sessions only.
                        </p>
                    )}

                    <div className="content-panel">
                        <h3>Today&apos;s Schedule</h3>
                        {summary.today.length === 0 ? (
                            <p style={{ color: "#64748b", fontSize: "14px" }}>
                                You have no sessions today.
                            </p>
                        ) : (
                            <ul>
                                {summary.today.map((session) => (
                                    <li key={session.id}>
                                        {session.startTime} · {session.sessionType} · {session.status}{" "}
                                        <Link href={`/doctor/appointments?sessionId=${session.id}`}>View appointments</Link>
                                    </li>
                                ))}
                            </ul>
                        )}
                    </div>
                </>
            )}
        </>
    );
}
