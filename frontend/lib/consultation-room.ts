export const MAX_CHAT_MESSAGE_LENGTH = 1000;

export interface ConsultationChatMessage {
  messageId: number;
  appointmentId: number;
  senderRole: "CUSTOMER" | "DOCTOR";
  senderLabel: string;
  fromCurrentUser: boolean;
  content: string;
  sentAt: string;
}

export interface CustomerConsultationRoom {
  appointmentId: number;
  bookingReference: string;
  doctorName: string;
  specialisationName: string;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "ONLINE" | "PHYSICAL";
  appointmentStatus: string;
  roomStatus: "NOT_STARTED" | "OPEN" | "ENDED";
  canJoin: boolean;
  canSendMessages: boolean;
  startedAt?: string;
  endedAt?: string;
  messages: ConsultationChatMessage[];
}

export function validateChatMessage(content: string): string | null {
  const trimmed = content.trim();
  if (!trimmed) {
    return "Message is required";
  }
  if (trimmed.length > MAX_CHAT_MESSAGE_LENGTH) {
    return `Message must be at most ${MAX_CHAT_MESSAGE_LENGTH} characters`;
  }
  return null;
}

export function extractChatMessagePayload(
  value: unknown,
): { content: string } | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }
  const record = value as Record<string, unknown>;
  if (typeof record.content !== "string") {
    return null;
  }
  return { content: record.content.trim() };
}
