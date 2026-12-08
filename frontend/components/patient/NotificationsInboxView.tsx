"use client";

import { useEffect, useState } from "react";
import { apiGet, apiPost } from "@/lib/api";
import {
  type CustomerNotification,
  type CustomerNotificationPage,
  formatNotificationTimestamp,
  formatNotificationTypeLabel,
  mergeUniqueNotifications,
} from "@/lib/customer-notifications";

export default function NotificationsInboxView() {
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<CustomerNotificationPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [markingId, setMarkingId] = useState<number | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;
    async function loadPage() {
      try {
        const result = await apiGet<CustomerNotificationPage>(
          `/notifications/me?page=${page}&size=10&unreadOnly=${unreadOnly}`,
        );
        if (!cancelled) {
          setData({
            ...result,
            items: mergeUniqueNotifications([], result.items),
          });
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load your notifications.",
          );
          setData(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void loadPage();
    return () => {
      cancelled = true;
    };
  }, [page, unreadOnly, reloadNonce]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      setReloadNonce((current) => current + 1);
    }, 20_000);
    return () => window.clearInterval(timer);
  }, []);

  function handleFilterChange(nextUnreadOnly: boolean) {
    if (nextUnreadOnly === unreadOnly) {
      return;
    }
    setLoading(true);
    setError("");
    setPage(0);
    setUnreadOnly(nextUnreadOnly);
  }

  function handleRefresh() {
    setLoading(true);
    setError("");
    setReloadNonce((current) => current + 1);
  }

  function handlePageChange(nextPage: number) {
    setLoading(true);
    setError("");
    setPage(nextPage);
  }

  async function handleMarkAsRead(notificationId: number) {
    setMarkingId(notificationId);
    setError("");
    try {
      const updated = await apiPost<CustomerNotification>(
        `/notifications/me/${notificationId}/read`,
        {},
      );
      setData((current) => {
        if (!current) {
          return current;
        }
        const nextItems = unreadOnly
          ? current.items.filter((item) => item.notificationId !== notificationId)
          : current.items.map((item) =>
              item.notificationId === notificationId ? updated : item,
            );
        return {
          ...current,
          items: nextItems,
          unreadCount: Math.max(0, current.unreadCount - 1),
        };
      });
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to update notification status.",
      );
    } finally {
      setMarkingId(null);
    }
  }

  return (
    <section className="appointments-history-card" aria-label="Customer notifications">
      <div className="appointments-toolbar">
        <div className="segmented-tabs" role="tablist" aria-label="Notification filter">
          <button
            type="button"
            role="tab"
            aria-selected={!unreadOnly}
            className={!unreadOnly ? "tab-button tab-button-active" : "tab-button"}
            onClick={() => handleFilterChange(false)}
          >
            All Notifications
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={unreadOnly}
            className={unreadOnly ? "tab-button tab-button-active" : "tab-button"}
            onClick={() => handleFilterChange(true)}
          >
            Unread {data ? `(${data.unreadCount})` : ""}
          </button>
        </div>

        <button type="button" className="secondary-button" onClick={handleRefresh}>
          Refresh
        </button>
      </div>

      {loading ? (
        <p className="discovery-status" role="status">
          Loading your notifications...
        </p>
      ) : error ? (
        <div className="profile-state" role="alert">
          <p className="auth-error">{error}</p>
          <button type="button" className="primary-button" onClick={handleRefresh}>
            Try Again
          </button>
        </div>
      ) : data && data.items.length > 0 ? (
        <>
          <ul className="notification-list">
            {data.items.map((item) => (
              <li
                key={item.notificationId}
                className={
                  item.read
                    ? "notification-item"
                    : "notification-item notification-item-unread"
                }
              >
                <div className="notification-item-top">
                  <div className="notification-item-badges">
                    <span className="notification-type-pill">
                      {formatNotificationTypeLabel(item.notificationType)}
                    </span>
                    <span className={item.read ? "payment-badge" : "availability-badge availability-open"}>
                      {item.read ? "Read" : "Unread"}
                    </span>
                  </div>
                  <span className="session-status-text">
                    {formatNotificationTimestamp(item.createdAt)}
                  </span>
                </div>

                <p className="notification-message">{item.message}</p>

                {!item.read && (
                  <div className="notification-item-actions">
                    <button
                      type="button"
                      className="secondary-button"
                      disabled={markingId === item.notificationId}
                      onClick={() => void handleMarkAsRead(item.notificationId)}
                    >
                      {markingId === item.notificationId ? "Marking..." : "Mark as Read"}
                    </button>
                  </div>
                )}
              </li>
            ))}
          </ul>

          {data.totalPages > 1 && (
            <nav className="discovery-pagination" aria-label="Notifications pagination">
              <button
                type="button"
                className="secondary-button"
                disabled={!data.hasPrevious}
                onClick={() => handlePageChange(data.page - 1)}
              >
                Previous
              </button>
              <span className="pagination-label">
                Page {data.page + 1} of {data.totalPages}
              </span>
              <button
                type="button"
                className="secondary-button"
                disabled={!data.hasNext}
                onClick={() => handlePageChange(data.page + 1)}
              >
                Next
              </button>
            </nav>
          )}
        </>
      ) : (
        <div className="discovery-state-card" role="status">
          <h3>{unreadOnly ? "No unread notifications" : "No notifications yet"}</h3>
          <p className="discovery-status">
            Queue alerts, session updates, and online consultation start notifications will appear
            here as they occur.
          </p>
        </div>
      )}
    </section>
  );
}
