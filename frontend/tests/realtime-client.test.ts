import { afterEach, describe, expect, it, vi } from "vitest";
import {
  applyAvailabilityUpdateToDoctors,
  applyAvailabilityUpdateToSessionDetail,
  applyQueueUpdateToAppointments,
  decodeStompFrames,
  encodeStompFrame,
  isAllowedRealtimeTopic,
  type RealtimeConnectionStatus,
  resolveRealtimeWsUrl,
  StompRealtimeClient,
  type WebSocketLike,
} from "@/lib/stomp-realtime-client";
import type { CustomerAppointmentSummary } from "@/lib/customer-appointments";
import type {
  PublicDoctorDiscoveryItem,
  PublicSessionDetail,
} from "@/lib/public-discovery";

class MockWebSocket implements WebSocketLike {
  readyState = 1;
  sent: string[] = [];
  closed = false;
  onopen: ((event: unknown) => void) | null = null;
  onmessage: ((event: { data: unknown }) => void) | null = null;
  onerror: ((event: unknown) => void) | null = null;
  onclose: ((event: unknown) => void) | null = null;

  send(data: string): void {
    this.sent.push(data);
  }

  close(): void {
    this.closed = true;
    this.readyState = 3;
  }

  simulateOpen(): void {
    this.onopen?.({});
  }

  simulateMessage(raw: string): void {
    this.onmessage?.({ data: raw });
  }

  simulateClose(): void {
    this.readyState = 3;
    this.onclose?.({});
  }
}

afterEach(() => {
  vi.useRealTimers();
});

describe("CT-12 realtime destination allowlist and WSS URL resolution", () => {
  it("allowlists only approved RT-01/RT-02 public session topics", () => {
    expect(isAllowedRealtimeTopic("/topic/sessions/availability")).toBe(true);
    expect(isAllowedRealtimeTopic("/topic/sessions/20/availability")).toBe(true);
    expect(isAllowedRealtimeTopic("/topic/sessions/20/queue")).toBe(true);

    expect(isAllowedRealtimeTopic("/topic/consultations/501")).toBe(false);
    expect(isAllowedRealtimeTopic("/topic/users/42/notifications")).toBe(false);
    expect(isAllowedRealtimeTopic("/topic/sessions/0/queue")).toBe(false);
    expect(isAllowedRealtimeTopic("/topic/all")).toBe(false);
  });

  it("resolves ws:// locally and wss:// automatically on HTTPS origins", () => {
    expect(
      resolveRealtimeWsUrl("", {
        protocol: "http:",
        host: "localhost:3000",
        hostname: "localhost",
      }),
    ).toBe("ws://localhost:8080/ws");

    expect(
      resolveRealtimeWsUrl("", {
        protocol: "https:",
        host: "medichannel.example.com",
        hostname: "medichannel.example.com",
      }),
    ).toBe("wss://medichannel.example.com/ws");

    expect(resolveRealtimeWsUrl("wss://realtime.example.com/ws")).toBe(
      "wss://realtime.example.com/ws",
    );
  });
});

describe("CT-12 STOMP 1.2 client lifecycle, deduplication, and reconnect", () => {
  it("rejects construction for unapproved destinations", () => {
    expect(
      () =>
        new StompRealtimeClient({
          url: "ws://localhost:8080/ws",
          destinations: ["/topic/consultations/501"],
          onMessage: () => {},
        }),
    ).toThrow("Disallowed realtime destination");
  });

  it("connects, subscribes, deduplicates duplicate eventIds, and re-subscribes on reconnect", () => {
    vi.useFakeTimers();
    const sockets: MockWebSocket[] = [];
    const received: Array<{ destination: string; payload: unknown }> = [];
    const statuses: RealtimeConnectionStatus[] = [];
    const reconnectSpy = vi.fn();

    const client = new StompRealtimeClient({
      url: "ws://localhost:8080/ws",
      destinations: ["/topic/sessions/20/queue", "/topic/sessions/availability"],
      baseReconnectMs: 500,
      webSocketFactory: () => {
        const ws = new MockWebSocket();
        sockets.push(ws);
        return ws;
      },
      onStatusChange: (status) => statuses.push(status),
      onReconnect: reconnectSpy,
      onMessage: (destination, payload) => received.push({ destination, payload }),
    });

    client.connect();
    expect(sockets).toHaveLength(1);
    sockets[0].simulateOpen();
    expect(decodeStompFrames(sockets[0].sent[0])[0].command).toBe("CONNECT");

    sockets[0].simulateMessage(encodeStompFrame("CONNECTED", { version: "1.2" }));
    expect(statuses).toContain("connected");
    expect(reconnectSpy).not.toHaveBeenCalled();
    expect(sockets[0].sent).toHaveLength(3); // CONNECT + 2 SUBSCRIBEs

    const queuePayload = JSON.stringify({
      eventId: "evt-1",
      sessionId: 20,
      sessionStatus: "IN_PROGRESS",
      nowServingNumber: 4,
      delayMinutes: 10,
      updatedAt: "2026-12-12T18:10:00+05:30",
    });
    const messageFrame = encodeStompFrame(
      "MESSAGE",
      { destination: "/topic/sessions/20/queue" },
      queuePayload,
    );

    // Deliver same event twice (duplicate/retry) -> received once
    sockets[0].simulateMessage(messageFrame);
    sockets[0].simulateMessage(messageFrame);
    // Malformed JSON is ignored safely
    sockets[0].simulateMessage(
      encodeStompFrame("MESSAGE", { destination: "/topic/sessions/20/queue" }, "{bad-json"),
    );
    expect(received).toHaveLength(1);

    // Drop connection -> enters reconnecting, then reconnects and invokes onReconnect
    sockets[0].simulateClose();
    expect(statuses[statuses.length - 1]).toBe("reconnecting");

    vi.advanceTimersByTime(500);
    expect(sockets).toHaveLength(2);
    sockets[1].simulateOpen();
    sockets[1].simulateMessage(encodeStompFrame("CONNECTED", { version: "1.2" }));

    expect(reconnectSpy).toHaveBeenCalledTimes(1);
    expect(sockets[1].sent).toHaveLength(3); // re-subscribed strictly to the 2 approved topics

    client.disconnect();
    expect(sockets[1].closed).toBe(true);
    expect(statuses[statuses.length - 1]).toBe("disconnected");
  });
});

describe("CT-12 live RT-01 and RT-02 UI state reducers", () => {
  it("applies booking/cancellation availability updates accurately without mutating unrelated sessions", () => {
    const doctors: PublicDoctorDiscoveryItem[] = [
      {
        id: 10,
        displayName: "Dr. Synthetic",
        slmcNumber: "SLMC-1",
        specialisationId: 1,
        specialisationName: "Cardiology",
        qualifications: "MBBS",
        consultationFee: 3500,
        bio: "Synthetic consultant bio",
        sessions: [
          {
            id: 20,
            sessionDate: "2026-12-15",
            startTime: "18:00:00",
            endTime: "20:00:00",
            sessionType: "ONLINE",
            fee: 3500,
            status: "OPEN",
            maxPatients: 10,
            numbersRemaining: 1,
            delayMinutes: 0,
            minutesPerPatient: 15,
            bookingOpen: true,
            bookingClosesAt: "2026-12-15T17:45:00+05:30",
          },
          {
            id: 21,
            sessionDate: "2026-12-16",
            startTime: "18:00:00",
            endTime: "20:00:00",
            sessionType: "PHYSICAL",
            roomNumber: "R-1",
            roomLocation: "Floor 1",
            fee: 3500,
            status: "OPEN",
            maxPatients: 10,
            numbersRemaining: 5,
            delayMinutes: 0,
            minutesPerPatient: 15,
            bookingOpen: true,
            bookingClosesAt: "2026-12-16T17:45:00+05:30",
          },
        ],
      },
    ];

    const afterLastBooked = applyAvailabilityUpdateToDoctors(doctors, {
      eventId: "e-full",
      sessionId: 20,
      numbersRemaining: 0,
      maxPatients: 10,
      bookingOpen: false,
      updatedAt: "2026-12-12T18:10:00+05:30",
    });
    expect(afterLastBooked[0].sessions[0].numbersRemaining).toBe(0);
    expect(afterLastBooked[0].sessions[0].bookingOpen).toBe(false);
    expect(afterLastBooked[0].sessions[1].numbersRemaining).toBe(5);

    const afterCancelled = applyAvailabilityUpdateToDoctors(afterLastBooked, {
      eventId: "e-reopen",
      sessionId: 20,
      numbersRemaining: 1,
      maxPatients: 10,
      bookingOpen: true,
      updatedAt: "2026-12-12T18:11:00+05:30",
    });
    expect(afterCancelled[0].sessions[0].numbersRemaining).toBe(1);
    expect(afterCancelled[0].sessions[0].bookingOpen).toBe(true);

    const detail: PublicSessionDetail = {
      id: 20,
      doctorId: 10,
      doctorName: "Dr. Synthetic",
      slmcNumber: "SLMC-1",
      specialisationId: 1,
      specialisationName: "Cardiology",
      qualifications: "MBBS",
      sessionDate: "2026-12-15",
      startTime: "18:00:00",
      endTime: "20:00:00",
      sessionType: "ONLINE",
      fee: 3500,
      status: "OPEN",
      maxPatients: 10,
      numbersRemaining: 2,
      delayMinutes: 0,
      minutesPerPatient: 15,
      bookingOpen: true,
      bookingClosesAt: "2026-12-15T17:45:00+05:30",
    };
    const updatedDetail = applyAvailabilityUpdateToSessionDetail(detail, {
      eventId: "e-detail",
      sessionId: 20,
      numbersRemaining: 0,
      maxPatients: 10,
      bookingOpen: false,
      updatedAt: "2026-12-12T18:12:00+05:30",
    });
    expect(updatedDetail?.numbersRemaining).toBe(0);
    expect(updatedDetail?.bookingOpen).toBe(false);
  });

  it("applies RT-01 now-serving and delay updates only to matching active appointments", () => {
    const items: CustomerAppointmentSummary[] = [
      {
        appointmentId: 501,
        bookingReference: "MC-501",
        sessionId: 20,
        doctorId: 10,
        doctorName: "Dr. A",
        specialisationName: "Cardiology",
        sessionDate: "2026-12-12",
        startTime: "18:00:00",
        endTime: "20:00:00",
        sessionType: "PHYSICAL",
        appointmentNumber: 7,
        estimatedTime: "19:30:00",
        estimatedDateTime: "2026-12-12T19:30:00+05:30",
        fee: 3500,
        status: "BOOKED",
        paymentStatus: "PENDING",
        sessionStatus: "IN_PROGRESS",
        delayMinutes: 0,
        nowServingNumber: 2,
        patientsAhead: 4,
        bookedAt: "2026-12-11T10:00:00+05:30",
      },
      {
        appointmentId: 502,
        bookingReference: "MC-502",
        sessionId: 20,
        doctorId: 10,
        doctorName: "Dr. A",
        specialisationName: "Cardiology",
        sessionDate: "2026-12-12",
        startTime: "18:00:00",
        endTime: "20:00:00",
        sessionType: "PHYSICAL",
        appointmentNumber: 3,
        estimatedTime: "18:30:00",
        estimatedDateTime: "2026-12-12T18:30:00+05:30",
        fee: 3500,
        status: "COMPLETED",
        paymentStatus: "PAID",
        sessionStatus: "IN_PROGRESS",
        delayMinutes: 0,
        bookedAt: "2026-12-11T09:00:00+05:30",
      },
    ];

    const updated = applyQueueUpdateToAppointments(items, {
      eventId: "q-1",
      sessionId: 20,
      sessionStatus: "IN_PROGRESS",
      nowServingNumber: 5,
      delayMinutes: 15,
      updatedAt: "2026-12-12T18:45:00+05:30",
    });

    expect(updated[0].nowServingNumber).toBe(5);
    expect(updated[0].patientsAhead).toBe(1); // #7 - #5 - 1 = 1
    expect(updated[0].delayMinutes).toBe(15);
    // Completed appointment keeps patientsAhead undefined
    expect(updated[1].patientsAhead).toBeUndefined();
  });
});
