"use client";

import { useCallback, useEffect, useState } from "react";
import {
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationFeedResponse,
} from "@/lib/notifications-api";
import {
  NOTIFICATIONS_SYNC_EVENT,
  notifyNotificationsChanged,
  subscribeUserNotifications,
} from "@/lib/realtime-client";

export default function NotificationsInboxView() {
  const [feed, setFeed] = useState<NotificationFeedResponse | null>(null);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const loadFeed = useCallback(async (nextPage: number, onlyUnread: boolean) => {
    setLoading(true);
    setError("");
    try {
      const response = await listNotifications({
        unreadOnly: onlyUnread,
        page: nextPage,
        size: 20,
      });
      setFeed(response);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to load notifications.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    async function fetchFeed() {
      try {
        const response = await listNotifications({
          unreadOnly,
          page,
          size: 20,
        });
        if (!active) return;
        setError("");
        setFeed(response);
      } catch (err) {
        if (!active) return;
        setError(err instanceof Error ? err.message : "Unable to load notifications.");
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void fetchFeed();
    return () => {
      active = false;
    };
  }, [page, unreadOnly]);

  useEffect(() => {
    const unsubscribe = subscribeUserNotifications((incoming) => {
      setFeed((previous) => {
        if (!previous) return previous;
        const alreadyExists = previous.content.some((item) => item.id === incoming.id);
        const withoutDuplicate = previous.content.filter((item) => item.id !== incoming.id);
        const nextUnread =
          !incoming.read && !alreadyExists ? previous.unreadCount + 1 : previous.unreadCount;
        if (page !== 0 || (unreadOnly && incoming.read)) {
          return { ...previous, unreadCount: nextUnread };
        }
        return {
          ...previous,
          unreadCount: nextUnread,
          totalElements: alreadyExists ? previous.totalElements : previous.totalElements + 1,
          content: [incoming, ...withoutDuplicate].slice(0, 20),
        };
      });
    });
    function handleSync() {
      void loadFeed(page, unreadOnly);
    }
    window.addEventListener(NOTIFICATIONS_SYNC_EVENT, handleSync);
    return () => {
      unsubscribe();
      window.removeEventListener(NOTIFICATIONS_SYNC_EVENT, handleSync);
    };
  }, [loadFeed, page, unreadOnly]);

  async function handleMarkRead(id: number) {
    setBusy(true);
    setError("");
    try {
      await markNotificationRead(id);
      await loadFeed(page, unreadOnly);
      notifyNotificationsChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to mark notification as read.");
    } finally {
      setBusy(false);
    }
  }

  async function handleMarkAllRead() {
    setBusy(true);
    setError("");
    try {
      await markAllNotificationsRead();
      await loadFeed(0, unreadOnly);
      setPage(0);
      notifyNotificationsChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to mark all notifications as read.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="content-panel">
      <div className="booking-card-heading">
        <div>
          <h3>Inbox ({feed?.unreadCount ?? 0} unread)</h3>
          <p>Queue calls, session delays, cancellations, and consultation updates.</p>
        </div>
        <div className="booking-actions">
          <button
            type="button"
            className="booking-button"
            onClick={() => {
              setLoading(true);
              setError("");
              setUnreadOnly((prev) => !prev);
              setPage(0);
            }}
          >
            {unreadOnly ? "Show All" : "Unread Only"}
          </button>
          <button
            type="button"
            className="booking-button booking-button-primary"
            disabled={busy || !feed || feed.unreadCount === 0}
            onClick={() => void handleMarkAllRead()}
          >
            Mark All Read
          </button>
        </div>
      </div>

      {error && (
        <p className="booking-notice booking-notice-error" role="alert" style={{ marginTop: "12px" }}>
          {error}
        </p>
      )}
      {loading && <p className="booking-empty" style={{ marginTop: "12px" }}>Loading notifications...</p>}

      {!loading && feed && feed.content.length === 0 && (
        <p className="booking-empty" style={{ marginTop: "12px" }}>
          {unreadOnly ? "You have no unread notifications." : "No notifications found."}
        </p>
      )}

      {!loading && feed && feed.content.length > 0 && (
        <div className="booking-list" style={{ marginTop: "14px" }}>
          {feed.content.map((item) => (
            <article key={item.id} className="booking-card">
              <div className="booking-card-heading">
                <div>
                  <h4>{item.notificationType.replace(/_/g, " ")}</h4>
                  <p>{item.message}</p>
                  <p style={{ fontSize: "12px" }}>{new Date(item.createdAt).toLocaleString()}</p>
                </div>
                <div className="booking-actions">
                  <span className="booking-status">{item.read ? "READ" : "UNREAD"}</span>
                  {!item.read && (
                    <button
                      type="button"
                      className="booking-button"
                      disabled={busy}
                      onClick={() => void handleMarkRead(item.id)}
                    >
                      Mark Read
                    </button>
                  )}
                </div>
              </div>
            </article>
          ))}
        </div>
      )}

      {feed && feed.totalPages > 1 && (
        <div className="booking-pagination" style={{ marginTop: "16px" }}>
          <button
            type="button"
            disabled={loading || page === 0}
            onClick={() => {
              setLoading(true);
              setError("");
              setPage((p) => Math.max(0, p - 1));
            }}
          >
            Previous
          </button>
          <span>
            Page {page + 1} of {feed.totalPages}
          </span>
          <button
            type="button"
            disabled={loading || page + 1 >= feed.totalPages}
            onClick={() => {
              setLoading(true);
              setError("");
              setPage((p) => p + 1);
            }}
          >
            Next
          </button>
        </div>
      )}
    </section>
  );
}
