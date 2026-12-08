"use client";

import { useEffect, useRef, useState } from "react";
import {
  isSessionAvailabilityUpdate,
  isSessionQueueUpdate,
  type RealtimeConnectionStatus,
  resolveRealtimeWsUrl,
  type SessionAvailabilityUpdate,
  type SessionQueueUpdate,
  StompRealtimeClient,
} from "@/lib/stomp-realtime-client";

interface UseAvailabilityRealtimeOptions {
  sessionId?: number;
  onUpdate: (update: SessionAvailabilityUpdate) => void;
  onReconnect?: () => void;
}

export function useAvailabilityRealtime({
  sessionId,
  onUpdate,
  onReconnect,
}: UseAvailabilityRealtimeOptions): { status: RealtimeConnectionStatus } {
  const [status, setStatus] = useState<RealtimeConnectionStatus>("connecting");
  const onUpdateRef = useRef(onUpdate);
  const onReconnectRef = useRef(onReconnect);

  useEffect(() => {
    onUpdateRef.current = onUpdate;
    onReconnectRef.current = onReconnect;
  }, [onUpdate, onReconnect]);

  useEffect(() => {
    const destination =
      sessionId && sessionId > 0
        ? `/topic/sessions/${sessionId}/availability`
        : "/topic/sessions/availability";

    const client = new StompRealtimeClient({
      url: resolveRealtimeWsUrl(),
      destinations: [destination],
      onStatusChange: setStatus,
      onReconnect: () => onReconnectRef.current?.(),
      onMessage: (_dest, payload) => {
        if (isSessionAvailabilityUpdate(payload)) {
          onUpdateRef.current(payload);
        }
      },
    });

    client.connect();
    return () => {
      client.disconnect();
    };
  }, [sessionId]);

  return { status };
}

interface UseSessionQueueRealtimeOptions {
  sessionIds: number[];
  onUpdate: (update: SessionQueueUpdate) => void;
  onReconnect?: () => void;
}

export function useSessionQueueRealtime({
  sessionIds,
  onUpdate,
  onReconnect,
}: UseSessionQueueRealtimeOptions): { status: RealtimeConnectionStatus } {
  const [status, setStatus] = useState<RealtimeConnectionStatus>("disconnected");
  const onUpdateRef = useRef(onUpdate);
  const onReconnectRef = useRef(onReconnect);

  useEffect(() => {
    onUpdateRef.current = onUpdate;
    onReconnectRef.current = onReconnect;
  }, [onUpdate, onReconnect]);

  const normalizedKey = Array.from(
    new Set(sessionIds.filter((id) => Number.isInteger(id) && id > 0)),
  )
    .sort((a, b) => a - b)
    .join(",");

  useEffect(() => {
    if (!normalizedKey) {
      return;
    }

    const destinations = normalizedKey
      .split(",")
      .map((id) => `/topic/sessions/${id}/queue`);

    const client = new StompRealtimeClient({
      url: resolveRealtimeWsUrl(),
      destinations,
      onStatusChange: setStatus,
      onReconnect: () => onReconnectRef.current?.(),
      onMessage: (_dest, payload) => {
        if (isSessionQueueUpdate(payload)) {
          onUpdateRef.current(payload);
        }
      },
    });

    client.connect();
    return () => {
      client.disconnect();
    };
  }, [normalizedKey]);

  return { status: normalizedKey ? status : "disconnected" };
}
