"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import type { CustomerDashboardData } from "@/lib/customer-dashboard";
import {
  formatNotificationTimestamp,
  formatNotificationTypeLabel,
} from "@/lib/customer-notifications";
import { formatFeeLkr, formatSessionTime } from "@/lib/public-discovery";
import { applyQueueUpdateToAppointments } from "@/lib/stomp-realtime-client";
import { useSessionQueueRealtime } from "@/lib/use-session-realtime";

export default function PatientDashboardOverview() {
  const [dashboard, setDashboard] = useState<CustomerDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;
    async function loadDashboard() {
      try {
        const result = await apiGet<CustomerDashboardData>("/customers/me/dashboard");
        if (!cancelled) {
          setDashboard(result);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load your dashboard.",
          );
          setDashboard(null);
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

  const upcomingSessionIds = dashboard
    ? dashboard.upcomingPreview.map((item) => item.sessionId)
    : [];

  const { status: queueStatus } = useSessionQueueRealtime({
    sessionIds: upcomingSessionIds,
    onUpdate: (update) => {
      setDashboard((current) =>
        current
          ? {
              ...current,
              upcomingPreview: applyQueueUpdateToAppointments(current.upcomingPreview, update),
            }
          : current,
      );
    },
    onReconnect: () => {
      setReloadNonce((current) => current + 1);
    },
  });

  const hasLiveSession = Boolean(
    dashboard?.upcomingPreview.some((item) => item.sessionStatus === "IN_PROGRESS"),
  );

  useEffect(() => {
    if (!hasLiveSession) {
      return;
    }
    const timer = window.setInterval(() => {
      setReloadNonce((current) => current + 1);
    }, 20_000);
    return () => window.clearInterval(timer);
  }, [hasLiveSession]);

  function handleRefresh() {
    setLoading(true);
    setError("");
    setReloadNonce((current) => current + 1);
  }

  return (
    <>
      <div className="stats-grid" aria-label="Customer appointment metrics">
        <StatCard
          title="Total Appointments"
          value={loading ? "—" : dashboard ? dashboard.totalAppointments : "—"}
          description={
            dashboard && dashboard.cancelledAppointments > 0
              ? `Includes ${dashboard.cancelledAppointments} cancelled`
              : "All your retained bookings"
          }
          icon="▣"
        />
        <StatCard
          title="Upcoming"
          value={loading ? "—" : dashboard ? dashboard.upcomingAppointments : "—"}
          description="Active scheduled visits"
          icon="◷"
        />
        <StatCard
          title="Completed"
          value={loading ? "—" : dashboard ? dashboard.completedAppointments : "—"}
          description="Finished consultations"
          icon="✓"
        />
        <StatCard
          title="Consulted Doctors"
          value={loading ? "—" : dashboard ? dashboard.consultedDoctors : "—"}
          description="Distinct doctors consulted"
          icon="⚕"
        />
      </div>

      {error && (
        <div className="content-panel" role="alert">
          <div className="profile-state">
            <p className="auth-error">{error}</p>
            <button type="button" className="primary-button" onClick={handleRefresh}>
              Try Again
            </button>
          </div>
        </div>
      )}

      <div className="content-panel">
        <div className="appointments-toolbar">
          <h3>Upcoming Appointments &amp; Live Queue</h3>
          <div className="discovery-filter-actions">
            {upcomingSessionIds.length > 0 && (
              <span
                className={
                  queueStatus === "connected"
                    ? "realtime-pill realtime-connected"
                    : "realtime-pill realtime-reconnecting"
                }
                role="status"
              >
                {queueStatus === "connected"
                  ? "Live Queue · Connected"
                  : queueStatus === "reconnecting"
                    ? "Live Queue · Reconnecting..."
                    : "Live Queue · Connecting..."}
              </span>
            )}
            <button type="button" className="secondary-button" onClick={handleRefresh}>
              Refresh Dashboard
            </button>
            <Link href="/patient/appointments" className="primary-button">
              Manage Appointments
            </Link>
          </div>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading your upcoming appointments...
          </p>
        ) : dashboard && dashboard.upcomingPreview.length > 0 ? (
          <div className="appointment-card-list">
            {dashboard.upcomingPreview.map((item) => (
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
                {item.sessionType === "ONLINE" && (
                  <div className="session-item-footer">
                    <span className="session-status-text">Session: {item.sessionStatus}</span>
                    <Link
                      href={`/patient/appointments/${item.appointmentId}/consultation`}
                      className="link-button"
                    >
                      Join Consultation
                    </Link>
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
          <h3>Recent Appointments</h3>
          <Link href="/patient/appointments" className="secondary-button">
            Full History
          </Link>
        </div>

        {loading ? (
          <p className="discovery-status" role="status">
            Loading your recent activity...
          </p>
        ) : dashboard && dashboard.recentAppointments.length > 0 ? (
          <div className="appointment-card-list">
            {dashboard.recentAppointments.map((item) => (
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
                  <span>Ref: {item.bookingReference}</span>
                  <span>
                    {item.sessionDate} · {formatSessionTime(item.startTime)}
                  </span>
                  <span>{item.sessionType}</span>
                  <span>{formatFeeLkr(item.fee)}</span>
                </div>
                {item.status === "COMPLETED" && (
                  <div className="session-item-footer">
                    <span className="session-status-text">Completed consultation</span>
                    <Link
                      href={`/patient/appointments/${item.appointmentId}/summary`}
                      className="link-button"
                    >
                      Summary &amp; Feedback
                    </Link>
                  </div>
                )}
              </div>
            ))}
          </div>
        ) : (
          <p className="discovery-status" role="status">
            You have no appointment history yet.
          </p>
        )}
      </div>

      <div className="content-panel">
        <div className="appointments-toolbar">
          <h3>
            Recent Notifications{" "}
            {dashboard && dashboard.unreadNotifications > 0
              ? `(${dashboard.unreadNotifications} unread)`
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
        ) : dashboard && dashboard.recentNotifications.length > 0 ? (
          <ul className="notification-list">
            {dashboard.recentNotifications.map((item) => (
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
