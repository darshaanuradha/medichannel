"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import type { CustomerAppointmentPage } from "@/lib/customer-appointments";
import {
  type CustomerNotificationPage,
  formatNotificationTimestamp,
  formatNotificationTypeLabel,
} from "@/lib/customer-notifications";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";

export default function PatientDashboardOverview() {
  const [data, setData] = useState<CustomerAppointmentPage | null>(null);
  const [notifications, setNotifications] = useState<CustomerNotificationPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;
    async function loadDashboard() {
      const [appointmentsResult, notificationsResult] = await Promise.allSettled([
        apiGet<CustomerAppointmentPage>("/appointments/me?view=upcoming&page=0&size=5"),
        apiGet<CustomerNotificationPage>("/notifications/me?page=0&size=3&unreadOnly=false"),
      ]);

      if (cancelled) {
        return;
      }

      if (appointmentsResult.status === "fulfilled") {
        setData(appointmentsResult.value);
        setError("");
      } else {
        setError(
          appointmentsResult.reason instanceof Error
            ? appointmentsResult.reason.message
            : "Unable to load your appointment summary.",
        );
        setData(null);
      }

      if (notificationsResult.status === "fulfilled") {
        setNotifications(notificationsResult.value);
      } else {
        setNotifications(null);
      }

      setLoading(false);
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

      <div className="content-panel">
        <div className="appointments-toolbar">
          <h3>
            Recent Notifications{" "}
            {notifications && notifications.unreadCount > 0
              ? `(${notifications.unreadCount} unread)`
              : ""}
          </h3>
          <Link href="/patient/notifications" className="secondary-button">
            Open Notifications
          </Link>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading your recent notifications...
          </p>
        ) : notifications && notifications.items.length > 0 ? (
          <ul className="notification-list">
            {notifications.items.map((item) => (
              <li
                key={item.notificationId}
                className={
                  item.read
                    ? "notification-item"
                    : "notification-item notification-item-unread"
                }
              >
                <div className="notification-item-top">
                  <span className="notification-type-pill">
                    {formatNotificationTypeLabel(item.notificationType)}
                  </span>
                  <span className="session-status-text">
                    {formatNotificationTimestamp(item.createdAt)}
                  </span>
                </div>
                <p className="notification-message">{item.message}</p>
              </li>
            ))}
          </ul>
        ) : (
          <p className="discovery-status" role="status">
            No notifications yet. Queue updates and session alerts will appear here.
          </p>
        )}
      </div>
    </>
  );
}
