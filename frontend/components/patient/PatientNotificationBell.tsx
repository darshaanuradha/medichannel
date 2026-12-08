"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { apiGet, apiPost } from "@/lib/api";
import {
  type CustomerNotification,
  type CustomerNotificationPage,
  formatNotificationTimestamp,
  formatNotificationTypeLabel,
  mergeUniqueNotifications,
} from "@/lib/customer-notifications";

export default function PatientNotificationBell() {
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<CustomerNotification[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [markingId, setMarkingId] = useState<number | null>(null);
  const [refreshNonce, setRefreshNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;
    async function loadRecent() {
      try {
        const result = await apiGet<CustomerNotificationPage>(
          "/notifications/me?page=0&size=5&unreadOnly=false",
        );
        if (!cancelled) {
          setItems((current) =>
            mergeUniqueNotifications(
              result.items,
              current.filter((existing) =>
                result.items.some((next) => next.notificationId === existing.notificationId),
              ),
            ),
          );
          setUnreadCount(result.unreadCount);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load notifications.",
          );
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void loadRecent();
    return () => {
      cancelled = true;
    };
  }, [refreshNonce]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      setRefreshNonce((current) => current + 1);
    }, 20_000);
    return () => window.clearInterval(timer);
  }, []);

  async function handleMarkRead(notificationId: number) {
    setMarkingId(notificationId);
    try {
      const updated = await apiPost<CustomerNotification>(
        `/notifications/me/${notificationId}/read`,
        {},
      );
      setItems((current) =>
        current.map((item) =>
          item.notificationId === notificationId ? updated : item,
        ),
      );
      setUnreadCount((current) => Math.max(0, current - 1));
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to mark notification as read.",
      );
    } finally {
      setMarkingId(null);
    }
  }

  return (
    <div className="notification-bell-wrap no-print">
      <button
        type="button"
        className="notification-button"
        aria-label={
          unreadCount > 0
            ? `Notifications (${unreadCount} unread)`
            : "Notifications"
        }
        aria-expanded={open}
        aria-haspopup="dialog"
        onClick={() => {
          setOpen((current) => !current);
          setRefreshNonce((current) => current + 1);
        }}
      >
        <span aria-hidden="true">🔔</span>
        {unreadCount > 0 && (
          <span className="notification-badge-count">
            {unreadCount > 99 ? "99+" : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div
          className="notification-popover"
          role="dialog"
          aria-label="Recent notifications"
        >
          <div className="notification-popover-header">
            <strong>Notifications</strong>
            <Link
              href="/patient/notifications"
              className="link-button"
              onClick={() => setOpen(false)}
            >
              View all
            </Link>
          </div>

          {loading ? (
            <p className="discovery-status">Loading notifications...</p>
          ) : error ? (
            <p className="auth-error" role="alert">
              {error}
            </p>
          ) : items.length === 0 ? (
            <p className="discovery-status">No notifications yet.</p>
          ) : (
            <ul className="notification-popover-list">
              {items.map((item) => (
                <li
                  key={item.notificationId}
                  className={
                    item.read
                      ? "notification-popover-item"
                      : "notification-popover-item notification-item-unread"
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
                  {!item.read && (
                    <button
                      type="button"
                      className="link-button"
                      disabled={markingId === item.notificationId}
                      onClick={() => void handleMarkRead(item.notificationId)}
                    >
                      {markingId === item.notificationId ? "Updating..." : "Mark as read"}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
