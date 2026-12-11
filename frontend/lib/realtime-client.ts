"use client";

import type { UserNotificationItem } from "@/lib/notifications-api";

export type RealtimeConnectionState = "disconnected" | "connecting" | "connected" | "error";

export interface SessionQueueUpdatePayload {
    sessionId: number;
    sessionStatus: string;
    currentAppointmentNumber: number | null;
    delayMinutes: number | null;
    updatedAppointmentId: number | null;
    updatedAppointmentNumber: number | null;
    updatedAppointmentStatus: string | null;
    updatedAt: string;
}

export interface SessionAvailabilityUpdatePayload {
    sessionId: number;
    sessionStatus: string;
    maxPatients: number;
    highestAppointmentNumber: number;
    bookedCount: number;
    remainingSlots: number;
    updatedAt: string;
}

export interface ConsultationMessagePayload {
    id: number;
    appointmentId: number;
    senderUserId: number;
    senderRole: "CUSTOMER" | "DOCTOR";
    message: string;
    sentAt: string;
}

export interface ConsultationTypingPayload {
    appointmentId: number;
    senderUserId: number;
    senderRole: "CUSTOMER" | "DOCTOR";
    typing: boolean;
    sentAt: string;
}

export type RealtimeSubscriptionCleanup = () => void;

type FrameListener = (body: string, headers: Record<string, string>) => void;
type ConnectionStateListener = (state: RealtimeConnectionState) => void;

interface RealtimeSessionCredentials {
    wsUrl: string;
    token: string;
    userId: number;
    role: string;
}

interface ParsedStompFrame {
    command: string;
    headers: Record<string, string>;
    body: string;
}

const MAX_BACKOFF_MS = 30_000;
const BASE_BACKOFF_MS = 1_000;

function escapeHeader(value: string): string {
    return value
        .replace(/\\/g, "\\\\")
        .replace(/\r/g, "\\r")
        .replace(/\n/g, "\\n")
        .replace(/:/g, "\\c");
}

function unescapeHeader(value: string): string {
    return value
        .replace(/\\r/g, "\r")
        .replace(/\\n/g, "\n")
        .replace(/\\c/g, ":")
        .replace(/\\\\/g, "\\");
}

function encodeStompFrame(
    command: string,
    headers: Record<string, string>,
    body = "",
): string {
    const headerLines = Object.entries(headers).map(
        ([key, val]) => `${escapeHeader(key)}:${escapeHeader(val)}`,
    );
    return `${command}\n${headerLines.join("\n")}\n\n${body}\0`;
}

function parseStompFrame(rawFrame: string): ParsedStompFrame | null {
    const trimmedLeading = rawFrame.replace(/^[\r\n]+/, "");
    if (!trimmedLeading) {
        return null;
    }

    const crlfSeparator = trimmedLeading.indexOf("\r\n\r\n");
    const lfSeparator = trimmedLeading.indexOf("\n\n");
    let headerEnd = -1;
    let bodyStartOffset = 0;

    if (lfSeparator !== -1 && (crlfSeparator === -1 || lfSeparator < crlfSeparator)) {
        headerEnd = lfSeparator;
        bodyStartOffset = 2;
    } else if (crlfSeparator !== -1) {
        headerEnd = crlfSeparator;
        bodyStartOffset = 4;
    }

    const headerBlock = headerEnd === -1 ? trimmedLeading : trimmedLeading.slice(0, headerEnd);
    const body = headerEnd === -1 ? "" : trimmedLeading.slice(headerEnd + bodyStartOffset);
    const lines = headerBlock.split(/\r?\n/);
    const command = lines[0]?.trim() ?? "";
    if (!command) {
        return null;
    }

    const headers: Record<string, string> = {};
    for (let i = 1; i < lines.length; i += 1) {
        const line = lines[i];
        const colonIndex = line.indexOf(":");
        if (colonIndex > 0) {
            const key = unescapeHeader(line.slice(0, colonIndex));
            const value = unescapeHeader(line.slice(colonIndex + 1));
            if (!(key in headers)) {
                headers[key] = value;
            }
        }
    }

    return { command, headers, body };
}

function normalizeBrowserWsUrl(wsUrl: string): string {
    if (typeof window !== "undefined" && window.location.protocol === "https:" && wsUrl.startsWith("ws://")) {
        return `wss://${wsUrl.slice("ws://".length)}`;
    }
    return wsUrl;
}

function isRealtimeSessionCredentials(value: unknown): value is RealtimeSessionCredentials {
    if (!value || typeof value !== "object") {
        return false;
    }
    const candidate = value as Record<string, unknown>;
    const numericUserId = typeof candidate.userId === "number"
        ? candidate.userId
        : (typeof candidate.userId === "string" && /^[1-9]\d*$/.test(candidate.userId)
            ? Number(candidate.userId)
            : NaN);
    return typeof candidate.wsUrl === "string"
        && typeof candidate.token === "string"
        && Number.isSafeInteger(numericUserId)
        && numericUserId > 0
        && typeof candidate.role === "string";
}

export class StompRealtimeClient {
    private socket: WebSocket | null = null;
    private state: RealtimeConnectionState = "disconnected";
    private stompConnected = false;
    private connectingPromise: Promise<void> | null = null;
    private manualDisconnect = false;
    private reconnectAttempt = 0;
    private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
    private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
    private incomingBuffer = "";
    private nextSubscriptionSeq = 1;

    private readonly listenersByDestination = new Map<string, Set<FrameListener>>();
    private readonly subIdByDestination = new Map<string, string>();
    private readonly destinationBySubId = new Map<string, string>();
    private readonly stateListeners = new Set<ConnectionStateListener>();

    getConnectionState(): RealtimeConnectionState {
        return this.state;
    }

    send(destination: string, payload: unknown): boolean {
        if (!this.socket || this.socket.readyState !== WebSocket.OPEN || !this.stompConnected) {
            return false;
        }
        try {
            this.socket.send(
                encodeStompFrame(
                    "SEND",
                    {
                        destination,
                        "content-type": "application/json",
                    },
                    JSON.stringify(payload),
                ),
            );
            return true;
        } catch {
            return false;
        }
    }

    onConnectionStateChange(listener: ConnectionStateListener): RealtimeSubscriptionCleanup {
        this.stateListeners.add(listener);
        listener(this.state);
        return () => {
            this.stateListeners.delete(listener);
        };
    }

    subscribe(destination: string, listener: FrameListener): RealtimeSubscriptionCleanup {
        let listeners = this.listenersByDestination.get(destination);
        const isNewDestination = !listeners;
        if (!listeners) {
            listeners = new Set();
            this.listenersByDestination.set(destination, listeners);
        }
        listeners.add(listener);

        if (isNewDestination && this.stompConnected) {
            this.sendSubscribeFrame(destination);
        }

        if (this.listenersByDestination.size > 0) {
            this.manualDisconnect = false;
            void this.ensureConnected();
        }

        return () => {
            const current = this.listenersByDestination.get(destination);
            if (!current) {
                return;
            }
            current.delete(listener);
            if (current.size === 0) {
                this.listenersByDestination.delete(destination);
                this.sendUnsubscribeFrame(destination);
            }
            if (this.listenersByDestination.size === 0) {
                this.disconnect();
            }
        };
    }

    subscribeJson<T>(
        destination: string,
        handler: (payload: T) => void,
    ): RealtimeSubscriptionCleanup {
        return this.subscribe(destination, (body) => {
            if (!body) {
                return;
            }
            try {
                const parsed = JSON.parse(body) as T;
                handler(parsed);
            } catch {
                // Ignore malformed JSON payloads without tearing down other subscribers.
            }
        });
    }

    disconnect(): void {
        this.manualDisconnect = true;
        this.clearReconnectTimer();
        this.clearHeartbeatTimer();
        this.stompConnected = false;

        if (this.socket) {
            const activeSocket = this.socket;
            this.socket = null;
            if (activeSocket.readyState === WebSocket.OPEN) {
                try {
                    activeSocket.send(encodeStompFrame("DISCONNECT", {}));
                } catch {
                    // Best-effort DISCONNECT before socket teardown.
                }
            }
            try {
                activeSocket.close();
            } catch {
                // Ignore errors while closing stale WebSocket connections.
            }
        }

        this.subIdByDestination.clear();
        this.destinationBySubId.clear();
        this.incomingBuffer = "";
        this.setState("disconnected");
    }

    private setState(nextState: RealtimeConnectionState): void {
        if (this.state === nextState) {
            return;
        }
        this.state = nextState;
        for (const listener of this.stateListeners) {
            listener(nextState);
        }
    }

    private async ensureConnected(): Promise<void> {
        if (
            typeof window === "undefined"
            || typeof WebSocket === "undefined"
            || this.listenersByDestination.size === 0
        ) {
            return;
        }
        if (
            this.socket
            && (this.socket.readyState === WebSocket.OPEN
                || this.socket.readyState === WebSocket.CONNECTING)
        ) {
            return;
        }
        if (this.connectingPromise) {
            return this.connectingPromise;
        }

        this.clearReconnectTimer();
        this.setState("connecting");

        this.connectingPromise = (async () => {
            try {
                const response = await fetch("/api/v1/realtime/session", {
                    cache: "no-store",
                    credentials: "same-origin",
                });
                if (response.status === 401 || response.status === 403) {
                    this.manualDisconnect = true;
                    this.setState("error");
                    return;
                }
                const payload: unknown = await response.json().catch(() => null);
                if (!response.ok || !isRealtimeSessionCredentials(payload)) {
                    this.setState("error");
                    this.scheduleReconnect();
                    return;
                }
                if (this.manualDisconnect || this.listenersByDestination.size === 0) {
                    this.setState("disconnected");
                    return;
                }

                const targetUrl = normalizeBrowserWsUrl(payload.wsUrl);
                this.openWebSocket(targetUrl, payload.token);
            } catch {
                this.setState("error");
                this.scheduleReconnect();
            } finally {
                this.connectingPromise = null;
            }
        })();

        return this.connectingPromise;
    }

    private openWebSocket(wsUrl: string, token: string): void {
        const ws = new WebSocket(wsUrl);
        this.socket = ws;
        this.stompConnected = false;
        this.incomingBuffer = "";

        ws.onopen = () => {
            if (this.socket !== ws || this.manualDisconnect) {
                ws.close();
                return;
            }
            ws.send(
                encodeStompFrame("CONNECT", {
                    "accept-version": "1.2,1.1,1.0",
                    "heart-beat": "15000,15000",
                    Authorization: `Bearer ${token}`,
                }),
            );
        };

        ws.onmessage = (event) => {
            if (this.socket !== ws || typeof event.data !== "string") {
                return;
            }
            this.handleIncomingChunk(event.data);
        };

        ws.onerror = () => {
            if (this.socket === ws) {
                this.setState("error");
            }
        };

        ws.onclose = () => {
            if (this.socket !== ws) {
                return;
            }
            this.socket = null;
            this.stompConnected = false;
            this.clearHeartbeatTimer();
            this.subIdByDestination.clear();
            this.destinationBySubId.clear();

            if (this.manualDisconnect || this.listenersByDestination.size === 0) {
                this.setState("disconnected");
                return;
            }
            this.setState("disconnected");
            this.scheduleReconnect();
        };
    }

    private handleIncomingChunk(chunk: string): void {
        this.incomingBuffer += chunk;
        let nullIndex = this.incomingBuffer.indexOf("\0");
        while (nullIndex !== -1) {
            const rawFrame = this.incomingBuffer.slice(0, nullIndex);
            this.incomingBuffer = this.incomingBuffer.slice(nullIndex + 1);
            const parsed = parseStompFrame(rawFrame);
            if (parsed) {
                this.handleFrame(parsed);
            }
            nullIndex = this.incomingBuffer.indexOf("\0");
        }
        if (/^[\r\n]+$/.test(this.incomingBuffer)) {
            this.incomingBuffer = "";
        }
    }

    private handleFrame(frame: ParsedStompFrame): void {
        if (frame.command === "CONNECTED") {
            this.stompConnected = true;
            this.reconnectAttempt = 0;
            this.setState("connected");
            this.configureHeartbeat(frame.headers["heart-beat"]);
            for (const destination of this.listenersByDestination.keys()) {
                this.sendSubscribeFrame(destination);
            }
            return;
        }

        if (frame.command === "MESSAGE") {
            const subId = frame.headers.subscription;
            const destination =
                (subId ? this.destinationBySubId.get(subId) : undefined)
                ?? frame.headers.destination;
            if (!destination) {
                return;
            }
            const listeners = this.listenersByDestination.get(destination);
            if (!listeners) {
                return;
            }
            for (const listener of Array.from(listeners)) {
                listener(frame.body, frame.headers);
            }
            return;
        }

        if (frame.command === "ERROR") {
            this.setState("error");
        }
    }

    private sendSubscribeFrame(destination: string): void {
        if (!this.socket || this.socket.readyState !== WebSocket.OPEN || !this.stompConnected) {
            return;
        }
        if (this.subIdByDestination.has(destination)) {
            return;
        }
        const subId = `sub-${this.nextSubscriptionSeq}`;
        this.nextSubscriptionSeq += 1;
        this.subIdByDestination.set(destination, subId);
        this.destinationBySubId.set(subId, destination);
        this.socket.send(
            encodeStompFrame("SUBSCRIBE", {
                id: subId,
                destination,
                ack: "auto",
            }),
        );
    }

    private sendUnsubscribeFrame(destination: string): void {
        const subId = this.subIdByDestination.get(destination);
        if (!subId) {
            return;
        }
        this.subIdByDestination.delete(destination);
        this.destinationBySubId.delete(subId);
        if (this.socket && this.socket.readyState === WebSocket.OPEN && this.stompConnected) {
            this.socket.send(encodeStompFrame("UNSUBSCRIBE", { id: subId }));
        }
    }

    private configureHeartbeat(serverHeartBeatHeader?: string): void {
        this.clearHeartbeatTimer();
        if (!serverHeartBeatHeader) {
            return;
        }
        const parts = serverHeartBeatHeader.split(",");
        const serverExpectsMs = Number(parts[1] ?? "0");
        if (!Number.isFinite(serverExpectsMs) || serverExpectsMs <= 0) {
            return;
        }
        const intervalMs = Math.max(10_000, serverExpectsMs);
        this.heartbeatTimer = setInterval(() => {
            if (this.socket && this.socket.readyState === WebSocket.OPEN && this.stompConnected) {
                try {
                    this.socket.send("\n");
                } catch {
                    // Closed socket will trigger onclose reconnect handling.
                }
            }
        }, intervalMs);
    }

    private scheduleReconnect(): void {
        if (this.reconnectTimer || this.manualDisconnect || this.listenersByDestination.size === 0) {
            return;
        }
        const exponential = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * 2 ** this.reconnectAttempt);
        const jitterFactor = 0.8 + Math.random() * 0.4;
        const delayMs = Math.round(exponential * jitterFactor);
        this.reconnectAttempt += 1;

        this.reconnectTimer = setTimeout(() => {
            this.reconnectTimer = null;
            void this.ensureConnected();
        }, delayMs);
    }

    private clearReconnectTimer(): void {
        if (this.reconnectTimer) {
            clearTimeout(this.reconnectTimer);
            this.reconnectTimer = null;
        }
    }

    private clearHeartbeatTimer(): void {
        if (this.heartbeatTimer) {
            clearInterval(this.heartbeatTimer);
            this.heartbeatTimer = null;
        }
    }
}

export const sharedRealtimeClient = new StompRealtimeClient();

export function subscribeUserNotifications(
    onNotification: (item: UserNotificationItem) => void,
): RealtimeSubscriptionCleanup {
    return sharedRealtimeClient.subscribeJson<UserNotificationItem>(
        "/user/queue/notifications",
        onNotification,
    );
}

export function subscribeSessionAvailability(
    sessionId: number,
    onUpdate: (payload: SessionAvailabilityUpdatePayload) => void,
): RealtimeSubscriptionCleanup {
    return sharedRealtimeClient.subscribeJson<SessionAvailabilityUpdatePayload>(
        `/topic/sessions/${sessionId}/availability`,
        onUpdate,
    );
}

export function subscribeSessionQueue(
    sessionId: number,
    onUpdate: (payload: SessionQueueUpdatePayload) => void,
): RealtimeSubscriptionCleanup {
    return sharedRealtimeClient.subscribeJson<SessionQueueUpdatePayload>(
        `/topic/sessions/${sessionId}/queue`,
        onUpdate,
    );
}

export function subscribeConsultationMessages(
    appointmentId: number,
    onMessage: (payload: ConsultationMessagePayload) => void,
): RealtimeSubscriptionCleanup {
    return sharedRealtimeClient.subscribeJson<ConsultationMessagePayload>(
        `/topic/consultations/${appointmentId}/messages`,
        onMessage,
    );
}

export function subscribeConsultationTyping(
    appointmentId: number,
    onTyping: (payload: ConsultationTypingPayload) => void,
): RealtimeSubscriptionCleanup {
    return sharedRealtimeClient.subscribeJson<ConsultationTypingPayload>(
        `/topic/consultations/${appointmentId}/typing`,
        onTyping,
    );
}

export function sendConsultationTyping(appointmentId: number, typing: boolean): boolean {
    return sharedRealtimeClient.send(`/app/consultations/${appointmentId}/typing`, { typing });
}

export const NOTIFICATIONS_SYNC_EVENT = "medichannel:notifications-updated";

export function notifyNotificationsChanged(): void {
    if (typeof window !== "undefined") {
        window.dispatchEvent(new CustomEvent(NOTIFICATIONS_SYNC_EVENT));
    }
}

type PublicAvailabilityListener = (payload: SessionAvailabilityUpdatePayload) => void;

let publicAvailabilitySource: EventSource | null = null;
const publicAvailabilityListeners = new Map<number, Set<PublicAvailabilityListener>>();

function ensurePublicAvailabilityStream(): void {
    if (typeof window === "undefined" || typeof EventSource === "undefined") {
        return;
    }
    if (publicAvailabilitySource) {
        return;
    }
    const source = new EventSource("/api/v1/public/availability/stream");
    source.addEventListener("availability", (event) => {
        if (!(event instanceof MessageEvent) || typeof event.data !== "string") {
            return;
        }
        try {
            const payload = JSON.parse(event.data) as SessionAvailabilityUpdatePayload;
            if (typeof payload.sessionId !== "number") {
                return;
            }
            const listeners = publicAvailabilityListeners.get(payload.sessionId);
            if (!listeners) {
                return;
            }
            for (const listener of listeners) {
                listener(payload);
            }
        } catch {
            // Ignore malformed event payloads
        }
    });
    publicAvailabilitySource = source;
}

function closePublicAvailabilityStreamIfIdle(): void {
    if (publicAvailabilityListeners.size === 0 && publicAvailabilitySource) {
        publicAvailabilitySource.close();
        publicAvailabilitySource = null;
    }
}

/**
 * Subscribes to live session slot availability over the public read-only SSE stream
 * so both unauthenticated guests and signed-in users see live RT-02 slot updates.
 */
export function subscribePublicSessionAvailability(
    sessionId: number,
    onUpdate: PublicAvailabilityListener,
): RealtimeSubscriptionCleanup {
    let listeners = publicAvailabilityListeners.get(sessionId);
    if (!listeners) {
        listeners = new Set();
        publicAvailabilityListeners.set(sessionId, listeners);
    }
    listeners.add(onUpdate);
    ensurePublicAvailabilityStream();

    return () => {
        const current = publicAvailabilityListeners.get(sessionId);
        if (current) {
            current.delete(onUpdate);
            if (current.size === 0) {
                publicAvailabilityListeners.delete(sessionId);
            }
        }
        closePublicAvailabilityStreamIfIdle();
    };
}
