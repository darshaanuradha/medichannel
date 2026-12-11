"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import StatCard from "@/components/common/StatCard";
import { apiGet, ApiError } from "@/lib/api";
import type { CustomerDashboardData } from "@/lib/customer-dashboard";
import {
  subscribeSessionQueue,
  subscribeUserNotifications,
} from "@/lib/realtime-client";

export default function PatientDashboardOverview() {
  const [dashboard, setDashboard] = useState<CustomerDashboardData | null>(null);
  const [refreshNonce, setRefreshNonce] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;

    async function loadDashboard() {
      try {
        const data = await apiGet<CustomerDashboardData>("/customers/me/dashboard");
        if (active) {
          setDashboard(data);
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
    }, 15000);

    return () => {
      active = false;
      window.clearInterval(intervalId);
    };
  }, [refreshNonce]);

  const upcomingSessionIdsKey = Array.from(
    new Set((dashboard?.upcomingPreview ?? []).map((item) => item.sessionId)),
  )
    .sort((a, b) => a - b)
    .join(",");

  useEffect(() => {
    const cleanups: Array<() => void> = [];
    if (upcomingSessionIdsKey) {
      for (const sessionId of upcomingSessionIdsKey.split(",").map(Number)) {
        cleanups.push(
          subscribeSessionQueue(sessionId, () => {
            setRefreshNonce((current) => current + 1);
          }),
        );
      }
    }
    cleanups.push(
      subscribeUserNotifications(() => {
        setRefreshNonce((current) => current + 1);
      }),
    );
    return () => {
      cleanups.forEach((cleanup) => cleanup());
    };
  }, [upcomingSessionIdsKey]);

  return (
    <>
      <div className="stats-grid">
        <StatCard
          title="Total Appointments"
          value={loading ? "..." : String(dashboard?.totalAppointments ?? 0)}
          description="All booked visits"
          icon="01"
        />
        <StatCard
          title="Upcoming Visits"
          value={loading ? "..." : String(dashboard?.upcomingAppointments ?? 0)}
          description="Active queue & scheduled"
          icon="02"
        />
        <StatCard
          title="Completed Visits"
          value={loading ? "..." : String(dashboard?.completedAppointments ?? 0)}
          description="Finished consultations"
          icon="03"
        />
        <StatCard
          title="Unread Notifications"
          value={loading ? "..." : String(dashboard?.unreadNotifications ?? 0)}
          description="Queue & session alerts"
          icon="04"
        />
      </div>

      {error && (
        <div className="content-panel" role="alert">
          <p className="booking-notice booking-notice-error">{error}</p>
        </div>
      )}

      <div className="content-panel">
        <div className="booking-card-heading">
          <div>
            <h3>Upcoming Appointments</h3>
            <p>Live queue positions and quick access to online consultations.</p>
          </div>
          <Link href="/patient/appointments" className="booking-button booking-button-primary">
            Manage Appointments
          </Link>
        </div>

        {loading && <p className="booking-empty">Loading upcoming appointments...</p>}
        {!loading && (!dashboard || dashboard.upcomingPreview.length === 0) && (
          <p className="booking-empty">You have no upcoming appointments scheduled right now.</p>
        )}

        {!loading && dashboard && dashboard.upcomingPreview.length > 0 && (
          <div className="booking-list" style={{ marginTop: "14px" }}>
            {dashboard.upcomingPreview.map((item) => (
              <article key={item.appointmentId} className="booking-card">
                <div className="booking-card-heading">
                  <div>
                    <h4>{item.doctorName}</h4>
                    <p>
                      {item.specialisationName} · {item.sessionDate} ({item.startTime} - {item.endTime})
                    </p>
                  </div>
                  <span className="booking-status">{item.status}</span>
                </div>
                <dl className="booking-details">
                  <div>
                    <dt>Queue Number</dt>
                    <dd>#{item.appointmentNumber}</dd>
                  </div>
                  <div>
                    <dt>Reference</dt>
                    <dd>{item.bookingReference}</dd>
                  </div>
                  <div>
                    <dt>Session Mode</dt>
                    <dd>{item.sessionType}</dd>
                  </div>
                  <div>
                    <dt>Now Serving</dt>
                    <dd>
                      {item.nowServingNumber != null && item.nowServingNumber > 0
                        ? `#${item.nowServingNumber}`
                        : "Not started"}
                    </dd>
                  </div>
                  <div>
                    <dt>Patients Ahead</dt>
                    <dd>{item.patientsAhead ?? "N/A"}</dd>
                  </div>
                </dl>
                <div className="booking-actions">
                  {item.sessionType === "ONLINE" && item.status === "IN_CONSULTATION" && (
                    <Link
                      href={`/patient/appointments/${item.appointmentId}/consultation`}
                      className="booking-button booking-button-primary"
                    >
                      Open Online Consultation
                    </Link>
                  )}
                  {item.sessionType === "ONLINE" && item.status === "COMPLETED" && (
                    <Link
                      href={`/patient/appointments/${item.appointmentId}/consultation`}
                      className="booking-button"
                    >
                      View Consultation Chat
                    </Link>
                  )}
                  <Link
                    href={`/patient/appointments/${item.appointmentId}/summary`}
                    className="booking-button"
                  >
                    Visit Summary
                  </Link>
                </div>
              </article>
            ))}
          </div>
        )}
      </div>

      <div className="content-panel">
        <div className="booking-card-heading">
          <div>
            <h3>Recent Notifications</h3>
            <p>Latest alerts sent to your account.</p>
          </div>
          <Link href="/patient/notifications" className="booking-button">
            View All Notifications
          </Link>
        </div>

        {!loading && (!dashboard || dashboard.recentNotifications.length === 0) && (
          <p className="booking-empty">No notifications yet.</p>
        )}

        {!loading && dashboard && dashboard.recentNotifications.length > 0 && (
          <div className="booking-list" style={{ marginTop: "14px" }}>
            {dashboard.recentNotifications.map((item) => (
              <div key={item.notificationId} className="booking-card">
                <div className="booking-card-heading">
                  <div>
                    <h4>{item.notificationType.replace(/_/g, " ")}</h4>
                    <p>{item.message}</p>
                  </div>
                  <span className="booking-status">{item.read ? "READ" : "UNREAD"}</span>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </>
  );
}
