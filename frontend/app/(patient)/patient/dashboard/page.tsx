"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import PageHeader from "@/components/common/PageHeader";
import StatCard from "@/components/common/StatCard";
import { ApiError } from "@/lib/api";
import {
    fetchAppointmentHistory,
    type CustomerAppointment,
    type PageResponse,
} from "@/lib/booking-contract";

export default function PatientDashboardPage() {
    const [history, setHistory] = useState<PageResponse<CustomerAppointment> | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    useEffect(() => {
        let active = true;

        async function loadDashboard() {
            try {
                const data = await fetchAppointmentHistory(0);
                if (active) {
                    setHistory(data);
                    setError("");
                }
            } catch (requestError) {
                if (active) {
                    if (requestError instanceof ApiError && requestError.status === 409) {
                        setError("Complete or verify your patient profile to view appointment activity.");
                    } else {
                        setError(
                            requestError instanceof Error
                                ? requestError.message
                                : "Unable to load your dashboard metrics right now.",
                        );
                    }
                }
            } finally {
                if (active) {
                    setLoading(false);
                }
            }
        }

        void loadDashboard();
        const intervalId = window.setInterval(() => {
            if (typeof document === "undefined" || document.visibilityState === "visible") {
                void loadDashboard();
            }
        }, 10000);

        return () => {
            active = false;
            window.clearInterval(intervalId);
        };
    }, []);

    const items = history?.content ?? [];
    const totalCount = history?.totalElements ?? 0;
    const upcomingCount = items.filter(
        (item) =>
            item.status === "BOOKED"
            || item.status === "ARRIVED"
            || item.status === "IN_CONSULTATION",
    ).length;
    const completedCount = items.filter((item) => item.status === "COMPLETED").length;
    const uniqueDoctorsCount = new Set(items.map((item) => item.doctorId)).size;
    const liveQueueItems = items.filter(
        (item) =>
            item.sessionStatus === "IN_PROGRESS"
            && (item.status === "BOOKED"
                || item.status === "ARRIVED"
                || item.status === "IN_CONSULTATION"),
    );

    return (
        <>
            <PageHeader
                title="Welcome to MediChannel"
                description="Manage your medical appointments, live consultation queue, and healthcare records."
            />

            <div className="stats-grid">
                <StatCard
                    title="Total Appointments"
                    value={loading ? "—" : String(totalCount)}
                    description="All recorded appointments"
                    icon="▣"
                />
                <StatCard
                    title="Upcoming"
                    value={loading ? "—" : String(upcomingCount)}
                    description="Booked or active consultations"
                    icon="◷"
                />
                <StatCard
                    title="Completed"
                    value={loading ? "—" : String(completedCount)}
                    description="Previous consultations"
                    icon="✓"
                />
                <StatCard
                    title="Doctors"
                    value={loading ? "—" : String(uniqueDoctorsCount)}
                    description="Consultants visited or booked"
                    icon="⚕"
                />
            </div>

            {liveQueueItems.length > 0 && (
                <div className="content-panel booking-panel" aria-label="Live queue status">
                    <div className="booking-section-heading">
                        <h3>Live Queue Updates</h3>
                        <p>Active sessions currently in progress.</p>
                    </div>
                    <div className="booking-list">
                        {liveQueueItems.map((item) => (
                            <article key={item.appointmentId} className="booking-card">
                                <div className="booking-card-heading">
                                    <div>
                                        <h4>
                                            Dr. {item.doctorName} · Appointment #{item.appointmentNumber}
                                        </h4>
                                        <p>{item.specialisationName} · {item.sessionType}</p>
                                    </div>
                                    <span className="booking-status">{item.status.replace(/_/g, " ")}</span>
                                </div>
                                <dl className="booking-details">
                                    <div>
                                        <dt>Now Serving</dt>
                                        <dd>
                                            {item.nowServing != null
                                                ? `#${item.nowServing}`
                                                : "Starting shortly"}
                                        </dd>
                                    </div>
                                    {item.patientsAhead != null && (
                                        <div>
                                            <dt>Patients Ahead</dt>
                                            <dd>{item.patientsAhead}</dd>
                                        </div>
                                    )}
                                </dl>
                                <div className="booking-actions">
                                    <Link href="/patient/appointments" className="primary-button">
                                        Open Appointment Console
                                    </Link>
                                </div>
                            </article>
                        ))}
                    </div>
                </div>
            )}

            <div className="content-panel" style={{ marginTop: "20px" }}>
                <h3>Recent Activity</h3>
                {loading ? (
                    <p style={{ color: "#64748b", fontSize: "14px" }}>
                        Loading your recent appointments...
                    </p>
                ) : error ? (
                    <p className="auth-error" role="alert">
                        {error}
                    </p>
                ) : items.length === 0 ? (
                    <div>
                        <p style={{ color: "#64748b", fontSize: "14px" }}>
                            You do not have any appointments yet.
                        </p>
                        <Link href="/patient/appointments" className="primary-button" style={{ marginTop: "12px" }}>
                            Book an Appointment
                        </Link>
                    </div>
                ) : (
                    <ul className="session-list" style={{ marginTop: "12px" }}>
                        {items.slice(0, 5).map((appointment) => (
                            <li key={appointment.appointmentId} className="session-item">
                                <div className="session-item-top">
                                    <span className="session-date">
                                        #{appointment.appointmentNumber} · Dr. {appointment.doctorName} ({appointment.specialisationName})
                                    </span>
                                    <span className="booking-status">
                                        {appointment.status.replace(/_/g, " ")}
                                    </span>
                                </div>
                                <div className="session-item-meta">
                                    <span>{appointment.sessionDate}</span>
                                    <span>{appointment.startTime.slice(0, 5)}–{appointment.endTime.slice(0, 5)}</span>
                                    <span>{appointment.sessionType}</span>
                                    {appointment.reason && <span>Reason: {appointment.reason}</span>}
                                </div>
                            </li>
                        ))}
                    </ul>
                )}
            </div>
        </>
    );
}
