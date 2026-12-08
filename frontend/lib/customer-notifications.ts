export interface CustomerNotification {
  notificationId: number;
  notificationType: string;
  message: string;
  read: boolean;
  createdAt: string;
}

export interface CustomerNotificationPage {
  items: CustomerNotification[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
  unreadCount: number;
}

const TYPE_LABELS: Record<string, string> = {
  APPOINTMENT_CALLED: "Your Turn",
  THREE_NUMBERS_AWAY: "3 Numbers Away",
  SESSION_DELAYED: "Session Delayed",
  SESSION_CANCELLED: "Session Cancelled",
  CONSULTATION_STARTED: "Consultation Started",
  APPOINTMENT_CANCELLED: "Appointment Cancelled",
};

export function formatNotificationTypeLabel(notificationType: string): string {
  const normalized = notificationType.trim().toUpperCase();
  return TYPE_LABELS[normalized] ?? normalized.replaceAll("_", " ");
}

export function mergeUniqueNotifications(
  existing: CustomerNotification[],
  incoming: CustomerNotification[],
): CustomerNotification[] {
  const byId = new Map<number, CustomerNotification>();
  for (const item of existing) {
    byId.set(item.notificationId, item);
  }
  for (const item of incoming) {
    byId.set(item.notificationId, item);
  }
  return Array.from(byId.values()).sort((left, right) => {
    const timeDiff = Date.parse(right.createdAt) - Date.parse(left.createdAt);
    if (!Number.isNaN(timeDiff) && timeDiff !== 0) {
      return timeDiff;
    }
    return right.notificationId - left.notificationId;
  });
}

export function formatNotificationTimestamp(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) {
    return isoTimestamp;
  }
  return parsed.toLocaleString("en-LK", {
    dateStyle: "medium",
    timeStyle: "short",
  });
}
