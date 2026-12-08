import type { CustomerAppointmentSummary } from "@/lib/customer-appointments";
import type {
  PublicDoctorDiscoveryItem,
  PublicSessionDetail,
} from "@/lib/public-discovery";

export type RealtimeConnectionStatus =
  | "connecting"
  | "connected"
  | "reconnecting"
  | "disconnected";

export interface SessionAvailabilityUpdate {
  eventId: string;
  sessionId: number;
  numbersRemaining: number;
  maxPatients: number;
  bookingOpen: boolean;
  updatedAt: string;
}

export interface SessionQueueUpdate {
  eventId: string;
  sessionId: number;
  sessionStatus: CustomerAppointmentSummary["sessionStatus"];
  nowServingNumber: number;
  delayMinutes: number;
  updatedAt: string;
}

export interface StompFrame {
  command: string;
  headers: Record<string, string>;
  body: string;
}

export interface WebSocketLike {
  readyState: number;
  send(data: string): void;
  close(): void;
  onopen: ((event: unknown) => void) | null;
  onmessage: ((event: { data: unknown }) => void) | null;
  onerror: ((event: unknown) => void) | null;
  onclose: ((event: unknown) => void) | null;
}

export type WebSocketFactory = (url: string, protocols?: string[]) => WebSocketLike;

const ALLOWED_PUBLIC_SESSION_TOPIC =
  /^\/topic\/sessions\/(?:availability|[1-9]\d{0,18}\/(?:availability|queue))$/;
const WS_OPEN = 1;
const MAX_SEEN_EVENTS = 200;
const BASE_RECONNECT_MS = 1000;
const MAX_RECONNECT_MS = 15_000;

export function isAllowedRealtimeTopic(destination: string): boolean {
  return ALLOWED_PUBLIC_SESSION_TOPIC.test(destination);
}

export function resolveRealtimeWsUrl(
  configuredUrl = process.env.NEXT_PUBLIC_WS_URL,
  browserLocation?: { protocol: string; host: string; hostname: string },
): string {
  if (configuredUrl && configuredUrl.trim()) {
    const trimmed = configuredUrl.trim();
    if (/^wss?:\/\/[^\s]+$/i.test(trimmed)) {
      return trimmed;
    }
  }

  const loc =
    browserLocation
    ?? (typeof window !== "undefined" ? window.location : undefined);

  if (loc) {
    if (loc.protocol === "https:") {
      return `wss://${loc.host}/ws`;
    }
    if (loc.hostname === "localhost" || loc.hostname === "127.0.0.1") {
      return "ws://localhost:8080/ws";
    }
    return `ws://${loc.host}/ws`;
  }

  return "ws://localhost:8080/ws";
}

export function encodeStompFrame(
  command: string,
  headers: Record<string, string> = {},
  body = "",
): string {
  const headerLines = Object.entries(headers).map(([key, value]) => `${key}:${value}`);
  return `${command}\n${headerLines.join("\n")}\n\n${body}\0`;
}

export function decodeStompFrames(rawData: string): StompFrame[] {
  const frames: StompFrame[] = [];
  const chunks = rawData.split("\0");

  for (const chunk of chunks) {
    const trimmedStart = chunk.replace(/^(?:\r?\n)+/, "");
    if (!trimmedStart) {
      continue;
    }

    const separatorMatch = trimmedStart.match(/\r?\n\r?\n/);
    const headerBlock = separatorMatch && separatorMatch.index !== undefined
      ? trimmedStart.slice(0, separatorMatch.index)
      : trimmedStart;
    const body = separatorMatch && separatorMatch.index !== undefined
      ? trimmedStart.slice(separatorMatch.index + separatorMatch[0].length)
      : "";

    const lines = headerBlock.split(/\r?\n/);
    const command = lines[0]?.trim() ?? "";
    if (!command) {
      continue;
    }

    const headers: Record<string, string> = {};
    for (let index = 1; index < lines.length; index += 1) {
      const line = lines[index];
      const colonIdx = line.indexOf(":");
      if (colonIdx > 0) {
        const key = line.slice(0, colonIdx).trim();
        const value = line.slice(colonIdx + 1).trim();
        headers[key] = value;
      }
    }

    frames.push({ command, headers, body });
  }

  return frames;
}

export interface StompRealtimeClientOptions {
  url: string;
  destinations: string[];
  onMessage: (destination: string, payload: unknown) => void;
  onStatusChange?: (status: RealtimeConnectionStatus) => void;
  onReconnect?: () => void;
  webSocketFactory?: WebSocketFactory;
  baseReconnectMs?: number;
}

export class StompRealtimeClient {
  private readonly url: string;
  private readonly destinations: string[];
  private readonly onMessage: (destination: string, payload: unknown) => void;
  private readonly onStatusChange?: (status: RealtimeConnectionStatus) => void;
  private readonly onReconnect?: () => void;
  private readonly webSocketFactory: WebSocketFactory;
  private readonly baseReconnectMs: number;

  private socket: WebSocketLike | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectAttempt = 0;
  private hasConnectedOnce = false;
  private closedManually = false;
  private readonly seenEventIds = new Set<string>();

  constructor(options: StompRealtimeClientOptions) {
    this.url = options.url;
    this.destinations = Array.from(new Set(options.destinations));
    for (const destination of this.destinations) {
      if (!isAllowedRealtimeTopic(destination)) {
        throw new Error(`Disallowed realtime destination: ${destination}`);
      }
    }
    this.onMessage = options.onMessage;
    this.onStatusChange = options.onStatusChange;
    this.onReconnect = options.onReconnect;
    this.webSocketFactory =
      options.webSocketFactory
      ?? ((url, protocols) => new WebSocket(url, protocols) as unknown as WebSocketLike);
    this.baseReconnectMs = options.baseReconnectMs ?? BASE_RECONNECT_MS;
  }

  connect(): void {
    if (this.closedManually || this.destinations.length === 0) {
      return;
    }

    this.onStatusChange?.(this.hasConnectedOnce ? "reconnecting" : "connecting");

    let ws: WebSocketLike;
    try {
      ws = this.webSocketFactory(this.url, ["v12.stomp"]);
    } catch {
      this.scheduleReconnect();
      return;
    }

    this.socket = ws;
    ws.onopen = () => {
      if (this.closedManually || this.socket !== ws) {
        return;
      }
      ws.send(
        encodeStompFrame("CONNECT", {
          "accept-version": "1.2",
          "heart-beat": "0,0",
        }),
      );
    };

    ws.onmessage = (event) => {
      if (this.closedManually || this.socket !== ws || typeof event.data !== "string") {
        return;
      }
      const frames = decodeStompFrames(event.data);
      for (const frame of frames) {
        if (frame.command === "CONNECTED") {
          const isReconnect = this.hasConnectedOnce;
          this.hasConnectedOnce = true;
          this.reconnectAttempt = 0;
          this.subscribeAll(ws);
          this.onStatusChange?.("connected");
          if (isReconnect) {
            this.onReconnect?.();
          }
        } else if (frame.command === "MESSAGE") {
          this.handleMessageFrame(frame);
        }
      }
    };

    ws.onerror = () => {
      // onclose handles reconnect cleanly
    };

    ws.onclose = () => {
      if (this.socket === ws) {
        this.socket = null;
      }
      if (!this.closedManually) {
        this.scheduleReconnect();
      }
    };
  }

  disconnect(): void {
    this.closedManually = true;
    if (this.reconnectTimer !== null) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.socket) {
      try {
        if (this.socket.readyState === WS_OPEN) {
          this.socket.send(encodeStompFrame("DISCONNECT"));
        }
        this.socket.close();
      } catch {
        // Ignore teardown errors
      }
      this.socket = null;
    }
    this.onStatusChange?.("disconnected");
  }

  private subscribeAll(ws: WebSocketLike): void {
    this.destinations.forEach((destination, index) => {
      if (!isAllowedRealtimeTopic(destination)) {
        return;
      }
      ws.send(
        encodeStompFrame("SUBSCRIBE", {
          id: `sub-${index}`,
          destination,
          ack: "auto",
        }),
      );
    });
  }

  private handleMessageFrame(frame: StompFrame): void {
    const destination = frame.headers.destination;
    if (!destination || !isAllowedRealtimeTopic(destination)) {
      return;
    }

    let payload: unknown;
    try {
      payload = JSON.parse(frame.body);
    } catch {
      return;
    }

    if (payload && typeof payload === "object" && "eventId" in payload) {
      const eventId = (payload as { eventId?: unknown }).eventId;
      if (typeof eventId === "string" && eventId) {
        if (this.seenEventIds.has(eventId)) {
          return;
        }
        this.seenEventIds.add(eventId);
        if (this.seenEventIds.size > MAX_SEEN_EVENTS) {
          const oldest = this.seenEventIds.values().next().value;
          if (oldest !== undefined) {
            this.seenEventIds.delete(oldest);
          }
        }
      }
    }

    this.onMessage(destination, payload);
  }

  private scheduleReconnect(): void {
    if (this.closedManually || this.reconnectTimer !== null) {
      return;
    }
    this.onStatusChange?.("reconnecting");
    const delay = Math.min(
      MAX_RECONNECT_MS,
      this.baseReconnectMs * Math.pow(2, this.reconnectAttempt),
    );
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect();
    }, delay);
  }
}

export function isSessionAvailabilityUpdate(
  value: unknown,
): value is SessionAvailabilityUpdate {
  if (!value || typeof value !== "object") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return (
    typeof record.sessionId === "number"
    && typeof record.numbersRemaining === "number"
    && typeof record.maxPatients === "number"
    && typeof record.bookingOpen === "boolean"
  );
}

const VALID_SESSION_STATUSES = new Set<CustomerAppointmentSummary["sessionStatus"]>([
  "SCHEDULED",
  "OPEN",
  "IN_PROGRESS",
  "COMPLETED",
  "CANCELLED",
]);

export function isSessionQueueUpdate(value: unknown): value is SessionQueueUpdate {
  if (!value || typeof value !== "object") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return (
    typeof record.sessionId === "number"
    && typeof record.sessionStatus === "string"
    && VALID_SESSION_STATUSES.has(
      record.sessionStatus as CustomerAppointmentSummary["sessionStatus"],
    )
    && typeof record.nowServingNumber === "number"
    && typeof record.delayMinutes === "number"
  );
}

export function applyAvailabilityUpdateToDoctors(
  doctors: PublicDoctorDiscoveryItem[],
  update: SessionAvailabilityUpdate,
): PublicDoctorDiscoveryItem[] {
  let changed = false;
  const next = doctors.map((doctor) => {
    let doctorChanged = false;
    const nextSessions = doctor.sessions.map((session) => {
      if (session.id !== update.sessionId) {
        return session;
      }
      const nextRemaining = Math.max(0, update.numbersRemaining);
      const nextBookingOpen =
        update.bookingOpen
        && nextRemaining > 0
        && (session.status === "OPEN" || session.status === "SCHEDULED");
      if (
        session.numbersRemaining === nextRemaining
        && session.maxPatients === update.maxPatients
        && session.bookingOpen === nextBookingOpen
      ) {
        return session;
      }
      doctorChanged = true;
      return {
        ...session,
        numbersRemaining: nextRemaining,
        maxPatients: update.maxPatients,
        bookingOpen: nextBookingOpen,
      };
    });

    if (!doctorChanged) {
      return doctor;
    }
    changed = true;
    return { ...doctor, sessions: nextSessions };
  });

  return changed ? next : doctors;
}

export function applyAvailabilityUpdateToSessionDetail(
  detail: PublicSessionDetail | null,
  update: SessionAvailabilityUpdate,
): PublicSessionDetail | null {
  if (!detail || detail.id !== update.sessionId) {
    return detail;
  }
  const nextRemaining = Math.max(0, update.numbersRemaining);
  return {
    ...detail,
    numbersRemaining: nextRemaining,
    maxPatients: update.maxPatients,
    bookingOpen:
      update.bookingOpen
      && nextRemaining > 0
      && (detail.status === "OPEN" || detail.status === "SCHEDULED"),
  };
}

export function applyQueueUpdateToAppointments(
  items: CustomerAppointmentSummary[],
  update: SessionQueueUpdate,
): CustomerAppointmentSummary[] {
  let changed = false;
  const next = items.map((item) => {
    if (item.sessionId !== update.sessionId) {
      return item;
    }

    const isTerminalAppointment =
      item.status === "COMPLETED"
      || item.status === "CANCELLED"
      || item.status === "NO_SHOW";

    let nextPatientsAhead = item.patientsAhead;
    if (!isTerminalAppointment && update.sessionStatus === "IN_PROGRESS") {
      if (item.status === "IN_CONSULTATION") {
        nextPatientsAhead = 0;
      } else {
        nextPatientsAhead = Math.max(
          0,
          item.appointmentNumber - update.nowServingNumber - 1,
        );
      }
    }

    if (
      item.sessionStatus === update.sessionStatus
      && item.nowServingNumber === update.nowServingNumber
      && item.delayMinutes === update.delayMinutes
      && item.patientsAhead === nextPatientsAhead
    ) {
      return item;
    }

    changed = true;
    return {
      ...item,
      sessionStatus: update.sessionStatus,
      nowServingNumber:
        update.sessionStatus === "IN_PROGRESS" ? update.nowServingNumber : undefined,
      delayMinutes: Math.max(0, update.delayMinutes),
      patientsAhead: nextPatientsAhead,
    };
  });

  return changed ? next : items;
}
