import { apiGet, apiPatch } from "@/lib/api";

export interface UserNotificationItem {
    id: number;
    notificationType: string;
    message: string;
    read: boolean;
    createdAt: string;
}

export interface NotificationFeedResponse {
    content: UserNotificationItem[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
    unreadCount: number;
}

export interface NotificationUnreadCountResponse {
    unreadCount: number;
}

export interface NotificationMarkAllReadResponse {
    updatedCount: number;
}

export interface ListNotificationsQuery {
    unreadOnly?: boolean;
    page?: number;
    size?: number;
}

export function listNotifications(
    query: ListNotificationsQuery = {},
): Promise<NotificationFeedResponse> {
    const params = new URLSearchParams();
    if (query.unreadOnly !== undefined) {
        params.set("unreadOnly", String(query.unreadOnly));
    }
    if (query.page !== undefined) {
        params.set("page", String(query.page));
    }
    if (query.size !== undefined) {
        params.set("size", String(query.size));
    }
    const qs = params.toString();
    return apiGet<NotificationFeedResponse>(`/notifications${qs ? `?${qs}` : ""}`);
}

export function getUnreadNotificationCount(): Promise<NotificationUnreadCountResponse> {
    return apiGet<NotificationUnreadCountResponse>("/notifications/unread-count");
}

export function markNotificationRead(id: number): Promise<UserNotificationItem> {
    return apiPatch<UserNotificationItem>(`/notifications/${id}/read`);
}

export function markAllNotificationsRead(): Promise<NotificationMarkAllReadResponse> {
    return apiPatch<NotificationMarkAllReadResponse>("/notifications/read-all");
}
