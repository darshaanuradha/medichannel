"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import AppIcon from "@/components/common/AppIcon";
import {
    listNotifications,
    markAllNotificationsRead,
    markNotificationRead,
    type UserNotificationItem,
} from "@/lib/notifications-api";
import {
    NOTIFICATIONS_SYNC_EVENT,
    notifyNotificationsChanged,
    sharedRealtimeClient,
    subscribeUserNotifications,
    type RealtimeConnectionState,
} from "@/lib/realtime-client";

interface NotificationBellProps {
    userId: number | string;
}

function formatColomboTimestamp(isoString: string): string {
    const parsed = new Date(isoString);
    if (Number.isNaN(parsed.getTime())) {
        return "";
    }
    return new Intl.DateTimeFormat("en-LK", {
        timeZone: "Asia/Colombo",
        month: "short",
        day: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        hour12: false,
    }).format(parsed);
}

function notificationTypeLabel(type: string): { text: string; toneClass: string } {
    if (type === "SESSION_CANCELLED") {
        return { text: "Session Cancelled", toneClass: "bg-rose-50 text-rose-700" };
    }
    if (type === "SESSION_DELAYED") {
        return { text: "Session Delayed", toneClass: "bg-amber-50 text-amber-800" };
    }
    return {
        text: type.replace(/_/g, " ").toLowerCase().replace(/\b\w/g, (char) => char.toUpperCase()),
        toneClass: "bg-slate-100 text-slate-700",
    };
}

export default function NotificationBell({ userId }: NotificationBellProps) {
    const normalizedUserId = String(userId).trim();
    const containerRef = useRef<HTMLDivElement | null>(null);
    const seenNotificationIdsRef = useRef<Set<number>>(new Set());
    const [open, setOpen] = useState(false);
    const [unreadOnly, setUnreadOnly] = useState(false);
    const [notifications, setNotifications] = useState<UserNotificationItem[]>([]);
    const [unreadCount, setUnreadCount] = useState(0);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [markingAll, setMarkingAll] = useState(false);
    const [markingId, setMarkingId] = useState<number | null>(null);
    const [connectionState, setConnectionState] =
        useState<RealtimeConnectionState>("disconnected");
    const [liveBanner, setLiveBanner] = useState<UserNotificationItem | null>(null);

    const loadFeed = useCallback(async (onlyUnread: boolean) => {
        setLoading(true);
        setError("");
        try {
            const response = await listNotifications({
                unreadOnly: onlyUnread,
                page: 0,
                size: 15,
            });
            response.content.forEach((item) => seenNotificationIdsRef.current.add(item.id));
            setNotifications(response.content);
            setUnreadCount(response.unreadCount);
        } catch (err: unknown) {
            setError(
                err instanceof Error
                    ? err.message
                    : "Unable to load notifications.",
            );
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
                    page: 0,
                    size: 15,
                });
                if (!active) {
                    return;
                }
                setError("");
                setNotifications(response.content);
                setUnreadCount(response.unreadCount);
            } catch (err: unknown) {
                if (!active) {
                    return;
                }
                setError(
                    err instanceof Error
                        ? err.message
                        : "Unable to load notifications.",
                );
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
    }, [unreadOnly, normalizedUserId]);

    useEffect(() => {
        const stopStateListener =
            sharedRealtimeClient.onConnectionStateChange(setConnectionState);
        const stopNotifications = subscribeUserNotifications((incoming) => {
            const alreadySeen = seenNotificationIdsRef.current.has(incoming.id);
            seenNotificationIdsRef.current.add(incoming.id);
            setNotifications((previous) => {
                const withoutDuplicate = previous.filter((item) => item.id !== incoming.id);
                if (unreadOnly && incoming.read) {
                    return withoutDuplicate;
                }
                return [incoming, ...withoutDuplicate].slice(0, 20);
            });
            if (!incoming.read && !alreadySeen) {
                setUnreadCount((count) => count + 1);
                setLiveBanner(incoming);
            }
        });
        function handleExternalSync() {
            void loadFeed(unreadOnly);
        }
        window.addEventListener(NOTIFICATIONS_SYNC_EVENT, handleExternalSync);

        return () => {
            stopNotifications();
            stopStateListener();
            window.removeEventListener(NOTIFICATIONS_SYNC_EVENT, handleExternalSync);
        };
    }, [loadFeed, unreadOnly, normalizedUserId]);

    useEffect(() => {
        if (!liveBanner) {
            return;
        }
        const timer = setTimeout(() => {
            setLiveBanner(null);
        }, 7000);
        return () => clearTimeout(timer);
    }, [liveBanner]);

    useEffect(() => {
        if (!open) {
            return;
        }
        function handlePointerDown(event: MouseEvent) {
            if (
                containerRef.current
                && event.target instanceof Node
                && !containerRef.current.contains(event.target)
            ) {
                setOpen(false);
            }
        }
        function handleEscape(event: KeyboardEvent) {
            if (event.key === "Escape") {
                setOpen(false);
            }
        }
        document.addEventListener("mousedown", handlePointerDown);
        document.addEventListener("keydown", handleEscape);
        return () => {
            document.removeEventListener("mousedown", handlePointerDown);
            document.removeEventListener("keydown", handleEscape);
        };
    }, [open]);

    async function handleMarkRead(item: UserNotificationItem) {
        if (item.read || markingId !== null) {
            return;
        }
        setMarkingId(item.id);
        setError("");
        try {
            const updated = await markNotificationRead(item.id);
            setNotifications((previous) => {
                if (unreadOnly) {
                    return previous.filter((entry) => entry.id !== updated.id);
                }
                return previous.map((entry) => (entry.id === updated.id ? updated : entry));
            });
            setUnreadCount((count) => Math.max(0, count - 1));
            if (liveBanner?.id === updated.id) {
                setLiveBanner(null);
            }
            notifyNotificationsChanged();
        } catch (err: unknown) {
            setError(
                err instanceof Error ? err.message : "Unable to mark notification as read.",
            );
        } finally {
            setMarkingId(null);
        }
    }

    async function handleMarkAllRead() {
        if (markingAll || unreadCount === 0) {
            return;
        }
        setMarkingAll(true);
        setError("");
        try {
            await markAllNotificationsRead();
            setNotifications((previous) =>
                unreadOnly ? [] : previous.map((item) => ({ ...item, read: true })),
            );
            setUnreadCount(0);
            setLiveBanner(null);
            notifyNotificationsChanged();
        } catch (err: unknown) {
            setError(
                err instanceof Error ? err.message : "Unable to mark all notifications as read.",
            );
        } finally {
            setMarkingAll(false);
        }
    }

    const visibleBadgeCount = useMemo(() => {
        if (unreadCount <= 0) {
            return null;
        }
        return unreadCount > 99 ? "99+" : String(unreadCount);
    }, [unreadCount]);

    return (
        <div
            ref={containerRef}
            className="relative"
            data-user-id={normalizedUserId}
        >
            <button
                type="button"
                className="notification-button cursor-pointer rounded-lg p-1.5 text-slate-700 hover:bg-slate-100"
                aria-label={
                    unreadCount > 0
                        ? `Notifications (${unreadCount} unread)`
                        : "Notifications"
                }
                aria-expanded={open}
                aria-haspopup="dialog"
                onClick={() => {
                    const nextOpen = !open;
                    setOpen(nextOpen);
                    if (nextOpen) {
                        setLiveBanner(null);
                        void loadFeed(unreadOnly);
                    }
                }}
            >
                <svg
                    aria-hidden="true"
                    viewBox="0 0 24 24"
                    width="19"
                    height="19"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.85"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                >
                    <path d="M10.268 21a2 2 0 0 0 3.464 0" />
                    <path d="M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326" />
                </svg>
                {visibleBadgeCount ? (
                    <span
                        className="notification-dot !h-auto !w-auto min-w-[18px] -right-1 -top-1 inline-flex items-center justify-center rounded-full bg-rose-600 px-1 text-[10px] font-bold leading-[18px] text-white"
                        data-testid="notification-unread-badge"
                    >
                        {visibleBadgeCount}
                    </span>
                ) : (
                    <span className="notification-dot hidden" aria-hidden="true" />
                )}
            </button>

            {liveBanner && !open && (
                <div
                    role="status"
                    className="absolute right-0 top-12 z-40 w-80 rounded-xl border border-amber-200 bg-white p-3 shadow-lg"
                >
                    <div className="flex items-start justify-between gap-2">
                        <div>
                            <span
                                className={`inline-block rounded-full px-2 py-0.5 text-[11px] font-semibold ${
                                    notificationTypeLabel(liveBanner.notificationType).toneClass
                                }`}
                            >
                                {notificationTypeLabel(liveBanner.notificationType).text}
                            </span>
                            <p className="mt-1.5 text-xs text-slate-700">{liveBanner.message}</p>
                        </div>
                        <button
                            type="button"
                            className="inline-flex items-center justify-center rounded p-0.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700"
                            aria-label="Dismiss notification alert"
                            onClick={() => setLiveBanner(null)}
                        >
                            <AppIcon name="close" size={14} />
                        </button>
                    </div>
                </div>
            )}

            {open && (
                <div
                    role="dialog"
                    aria-label="Notifications panel"
                    className="absolute right-0 top-11 z-50 w-96 max-w-[calc(100vw-2rem)] rounded-xl border border-slate-200 bg-white shadow-xl"
                >
                    <div className="flex items-center justify-between border-b border-slate-100 px-4 py-3">
                        <div className="flex items-center gap-2">
                            <h2 className="text-sm font-semibold text-slate-900">Notifications</h2>
                            <span
                                className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-medium ${
                                    connectionState === "connected"
                                        ? "bg-emerald-50 text-emerald-700"
                                        : "bg-slate-100 text-slate-600"
                                }`}
                            >
                                <span
                                    className={`h-1.5 w-1.5 rounded-full ${
                                        connectionState === "connected"
                                            ? "bg-emerald-500"
                                            : "bg-slate-400"
                                    }`}
                                />
                                {connectionState === "connected" ? "Live" : "Syncing"}
                            </span>
                        </div>
                        <button
                            type="button"
                            className="text-xs font-medium text-sky-700 hover:underline disabled:cursor-not-allowed disabled:opacity-40"
                            disabled={markingAll || unreadCount === 0}
                            onClick={() => void handleMarkAllRead()}
                        >
                            {markingAll ? "Updating..." : "Mark all read"}
                        </button>
                    </div>

                    <div className="flex items-center gap-2 border-b border-slate-100 px-4 py-2">
                        <button
                            type="button"
                            className={`rounded-md px-2.5 py-1 text-xs font-medium ${
                                !unreadOnly
                                    ? "bg-slate-900 text-white"
                                    : "text-slate-600 hover:bg-slate-100"
                            }`}
                            onClick={() => {
                                setLoading(true);
                                setError("");
                                setUnreadOnly(false);
                            }}
                        >
                            All
                        </button>
                        <button
                            type="button"
                            className={`rounded-md px-2.5 py-1 text-xs font-medium ${
                                unreadOnly
                                    ? "bg-slate-900 text-white"
                                    : "text-slate-600 hover:bg-slate-100"
                            }`}
                            onClick={() => {
                                setLoading(true);
                                setError("");
                                setUnreadOnly(true);
                            }}
                        >
                            Unread ({unreadCount})
                        </button>
                    </div>

                    {error && (
                        <div
                            role="alert"
                            className="border-b border-rose-100 bg-rose-50 px-4 py-2 text-xs text-rose-700"
                        >
                            {error}
                        </div>
                    )}

                    <div className="max-h-96 overflow-y-auto divide-y divide-slate-100">
                        {loading && notifications.length === 0 ? (
                            <p className="px-4 py-6 text-center text-xs text-slate-500">
                                Loading notifications...
                            </p>
                        ) : notifications.length === 0 ? (
                            <p className="px-4 py-6 text-center text-xs text-slate-500">
                                {unreadOnly
                                    ? "No unread notifications."
                                    : "You have no notifications yet."}
                            </p>
                        ) : (
                            notifications.map((item) => {
                                const badge = notificationTypeLabel(item.notificationType);
                                return (
                                    <div
                                        key={item.id}
                                        className={`px-4 py-3 ${
                                            item.read ? "bg-white" : "bg-sky-50/40"
                                        }`}
                                    >
                                        <div className="flex items-center justify-between gap-2">
                                            <span
                                                className={`rounded-full px-2 py-0.5 text-[11px] font-semibold ${badge.toneClass}`}
                                            >
                                                {badge.text}
                                            </span>
                                            <span className="text-[11px] text-slate-400">
                                                {formatColomboTimestamp(item.createdAt)}
                                            </span>
                                        </div>
                                        <p className="mt-1.5 text-xs leading-relaxed text-slate-700">
                                            {item.message}
                                        </p>
                                        {!item.read && (
                                            <div className="mt-2 flex justify-end">
                                                <button
                                                    type="button"
                                                    className="text-[11px] font-medium text-sky-700 hover:underline disabled:opacity-50"
                                                    disabled={markingId === item.id}
                                                    onClick={() => void handleMarkRead(item)}
                                                >
                                                    {markingId === item.id
                                                        ? "Marking..."
                                                        : "Mark as read"}
                                                </button>
                                            </div>
                                        )}
                                    </div>
                                );
                            })
                        )}
                    </div>
                </div>
            )}
        </div>
    );
}
