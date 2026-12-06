"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import type { CustomerAppointmentPage } from "@/lib/customer-appointments";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";

export default function PatientDashboardOverview() {
  const [data, setData] = useState<CustomerAppointmentPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;
    async function loadDashboard() {
      try {
        const result = await apiGet<CustomerAppointmentPage>(
          "/appointments/me?view=upcoming&page=0&size=5",
        );
        if (!cancelled) {
          setData(result);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load your appointment summary.",
          );
          setData(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }
    void loadDashboard();
    return () => {
      cancelled = true;
    };
  }, [reloadNonce]);

  function handleRetry() {
    setLoading(true);
    setError("");
    setReloadNonce((current) => current + 1);
  }

  return (
    <>
      <div className="stats-grid">
        <StatCard
          title="Total Appointments"
          value={loading ? "—" : String(data?.totalAppointmentsCount ?? 0)}
          description="All your appointments"
          icon="▣"
        />
        <StatCard
          title="Upcoming"
          value={loading ? "—" : String(data?.upcomingCount ?? 0)}
          description="Active scheduled visits"
          icon="◷"
        />
        <StatCard
          title="Completed"
          value={loading ? "—" : String(data?.completedCount ?? 0)}
          description="Completed consultations"
          icon="✓"
        />
        <StatCard
          title="Doctors"
          value={loading ? "—" : String(data?.distinctDoctorsCount ?? 0)}
          description="Consultants booked"
          icon="⚕"
        />
      </div>

      <div className="content-panel">
        <div className="appointments-toolbar">
          <h3>Upcoming Appointments &amp; Queue</h3>
          <Link href="/patient/appointments" className="primary-button">
            Manage Appointments
          </Link>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading your upcoming appointments...
          </p>
        ) : error ? (
          <div className="profile-state" role="alert">
            <p className="auth-error">{error}</p>
            <button type="button" className="primary-button" onClick={handleRetry}>
              Try Again
            </button>
          </div>
        ) : data && data.items.length > 0 ? (
          <div className="appointment-card-list">
            {data.items.map((item) => (
              <div key={item.appointmentId} className="session-item">
                <div className="session-item-top">
                  <span className="session-date">
                    #{item.appointmentNumber} · {item.doctorName} ({item.specialisationName})
                  </span>
                  <span className={`status-badge status-${item.status.toLowerCase()}`}>
                    {item.status.replace("_", " ")}
                  </span>
                </div>
                <div className="session-item-meta">
                  <span>
                    {item.sessionDate} · Est. {formatSessionTime(item.estimatedTime)}
                  </span>
                  <span>{item.sessionType}</span>
                  {item.sessionType === "PHYSICAL" && item.roomNumber && (
                    <span>Room {item.roomNumber}</span>
                  )}
                  <span>{formatFeeLkr(item.fee)}</span>
                  <span>Payment: {item.paymentStatus}</span>
                </div>
                {item.sessionStatus === "IN_PROGRESS" && item.nowServingNumber !== undefined && (
                  <div className="queue-strip" role="status">
                    <span>
                      Now Serving: <strong>#{item.nowServingNumber}</strong>
                    </span>
                    {item.patientsAhead !== undefined && (
                      <span>
                        {item.patientsAhead === 0
                          ? "You are next!"
                          : `${item.patientsAhead} ahead`}
                      </span>
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        ) : (
          <p className="discovery-status" role="status">
            No upcoming appointments scheduled. Visit{" "}
            <Link href="/patient/appointments" className="link-button">
              My Appointments
            </Link>{" "}
            to book a consultation.
          </p>
        )}
      </div>
    </>
  );
}
