"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import {
  fetchChatMessages,
  fetchConsultationSummary,
  sendChatMessage,
  type CustomerChatHistory,
  type CustomerConsultationSummary,
} from "@/lib/booking-contract";
import {
  sendConsultationTyping,
  sharedRealtimeClient,
  subscribeConsultationMessages,
  subscribeConsultationTyping,
  subscribeSessionQueue,
  type RealtimeConnectionState,
} from "@/lib/realtime-client";

interface ConsultationRoomViewProps {
  appointmentId: number;
}

export default function ConsultationRoomView({ appointmentId }: ConsultationRoomViewProps) {
  const [summary, setSummary] = useState<CustomerConsultationSummary | null>(null);
  const [chat, setChat] = useState<CustomerChatHistory | null>(null);
  const [draft, setDraft] = useState("");
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const [connectionState, setConnectionState] = useState<RealtimeConnectionState>(
    sharedRealtimeClient.getConnectionState(),
  );
  const [doctorTyping, setDoctorTyping] = useState(false);
  const typingResetRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const localTypingRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const summaryStatusRef = useRef<string | null>(null);

  const refreshMessagesOnly = useCallback(async () => {
    try {
      const chatData = await fetchChatMessages(appointmentId);
      setChat(chatData);
      setError("");
      if (summaryStatusRef.current && summaryStatusRef.current !== chatData.appointmentStatus) {
        const updatedSummary = await fetchConsultationSummary(appointmentId);
        summaryStatusRef.current = updatedSummary.appointmentStatus;
        setSummary(updatedSummary);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to refresh consultation messages.");
    }
  }, [appointmentId]);

  useEffect(() => {
    let active = true;
    async function fetchInitialRoom() {
      try {
        const [summaryData, chatData] = await Promise.all([
          fetchConsultationSummary(appointmentId),
          fetchChatMessages(appointmentId),
        ]);
        if (!active) return;
        summaryStatusRef.current = summaryData.appointmentStatus;
        setSummary(summaryData);
        setChat(chatData);
        setError("");
      } catch (err) {
        if (!active) return;
        setError(err instanceof Error ? err.message : "Unable to load consultation room.");
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void fetchInitialRoom();

    const unsubState = sharedRealtimeClient.onConnectionStateChange(setConnectionState);

    const intervalId = window.setInterval(() => {
      if (typeof document === "undefined" || document.visibilityState === "visible") {
        void refreshMessagesOnly();
      }
    }, 15000);

    return () => {
      active = false;
      unsubState();
      window.clearInterval(intervalId);
      if (typingResetRef.current) clearTimeout(typingResetRef.current);
      if (localTypingRef.current) clearTimeout(localTypingRef.current);
    };
  }, [appointmentId, refreshMessagesOnly]);

  const canSubscribeRealtime =
    summary?.sessionType === "ONLINE"
    && (summary.appointmentStatus === "IN_CONSULTATION"
      || summary.appointmentStatus === "COMPLETED");

  useEffect(() => {
    if (!canSubscribeRealtime) {
      return;
    }
    let active = true;
    const unsubMessages = subscribeConsultationMessages(appointmentId, (incoming) => {
      if (!active) return;
      setChat((prev) => {
        if (!prev) return prev;
        if (prev.messages.some((m) => m.id === incoming.id)) return prev;
        return {
          ...prev,
          messages: [
            ...prev.messages,
            {
              id: incoming.id,
              senderRole: incoming.senderRole,
              ownMessage: incoming.senderRole === "CUSTOMER",
              message: incoming.message,
              sentAt: incoming.sentAt,
            },
          ],
        };
      });
      if (incoming.senderRole === "DOCTOR") {
        setDoctorTyping(false);
      }
    });
    const unsubTyping = subscribeConsultationTyping(appointmentId, (event) => {
      if (!active || event.senderRole === "CUSTOMER") return;
      setDoctorTyping(event.typing);
      if (typingResetRef.current) clearTimeout(typingResetRef.current);
      if (event.typing) {
        typingResetRef.current = setTimeout(() => setDoctorTyping(false), 4000);
      }
    });
    const sessionId = summary?.sessionId;
    const unsubQueue = typeof sessionId === "number" && sessionId > 0
      ? subscribeSessionQueue(sessionId, (event) => {
          if (!active) return;
          if (event.updatedAppointmentId === appointmentId && event.updatedAppointmentStatus) {
            const nextStatus = event.updatedAppointmentStatus as CustomerChatHistory["appointmentStatus"];
            summaryStatusRef.current = nextStatus;
            setChat((prev) =>
              prev
                ? {
                    ...prev,
                    appointmentStatus: nextStatus,
                    canSendMessages: nextStatus === "IN_CONSULTATION",
                  }
                : prev,
            );
            if (nextStatus !== "IN_CONSULTATION") {
              setDoctorTyping(false);
            }
          } else if (event.sessionStatus === "COMPLETED" || event.sessionStatus === "CANCELLED") {
            setChat((prev) => (prev ? { ...prev, canSendMessages: false } : prev));
            setDoctorTyping(false);
          }
        })
      : () => undefined;

    return () => {
      active = false;
      unsubMessages();
      unsubTyping();
      unsubQueue();
    };
  }, [appointmentId, canSubscribeRealtime, summary?.sessionId]);

  async function handleSend(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = draft.trim();
    if (!trimmed) {
      return;
    }
    setSending(true);
    setError("");
    try {
      await sendChatMessage(appointmentId, trimmed);
      sendConsultationTyping(appointmentId, false);
      setDraft("");
      await refreshMessagesOnly();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to send message.");
    } finally {
      setSending(false);
    }
  }

  return (
    <section className="content-panel">
      <div className="booking-card-heading">
        <div>
          <h3>{summary ? `${summary.doctorName} · ${summary.specialisationName}` : `Appointment #${appointmentId}`}</h3>
          {summary && (
            <p>
              Ref {summary.bookingReference} · {summary.sessionDate} ({summary.startTime} - {summary.endTime})
            </p>
          )}
          <p style={{ fontSize: "13px", color: "var(--muted)" }}>
            Realtime status: <strong>{connectionState === "connected" ? "Live" : connectionState}</strong>
          </p>
        </div>
        <div className="booking-actions">
          <Link href={`/patient/appointments/${appointmentId}/summary`} className="booking-button">
            Visit Summary
          </Link>
          <Link href="/patient/appointments" className="booking-button">
            Back to Appointments
          </Link>
        </div>
      </div>

      {error && (
        <p className="booking-notice booking-notice-error" role="alert" style={{ marginTop: "12px" }}>
          {error}
        </p>
      )}
      {loading && <p className="booking-empty" style={{ marginTop: "12px" }}>Loading consultation room...</p>}

      {!loading && chat && (
        <div style={{ marginTop: "16px", display: "grid", gap: "14px" }}>
          {doctorTyping && (
            <p role="status" style={{ color: "var(--primary)", fontSize: "13px", margin: 0 }}>
              Doctor is typing...
            </p>
          )}
          <div className="booking-list">
            {chat.messages.length === 0 ? (
              <p className="booking-empty">No messages in this consultation yet.</p>
            ) : (
              chat.messages.map((msg) => (
                <div key={msg.id} className="booking-card">
                  <div className="booking-card-heading">
                    <strong>{msg.ownMessage ? "You" : "Doctor"}</strong>
                    <span style={{ fontSize: "12px", color: "var(--muted)" }}>
                      {new Date(msg.sentAt).toLocaleString()}
                    </span>
                  </div>
                  <p style={{ margin: 0 }}>{msg.message}</p>
                </div>
              ))
            )}
          </div>

          {chat.canSendMessages ? (
            <form onSubmit={(e) => void handleSend(e)} style={{ display: "grid", gap: "10px" }}>
              <label className="booking-field">
                <span>Send a message to your doctor</span>
                <input
                  type="text"
                  value={draft}
                  maxLength={1000}
                  onChange={(e) => {
                    setDraft(e.target.value);
                    sendConsultationTyping(appointmentId, e.target.value.trim().length > 0);
                    if (localTypingRef.current) clearTimeout(localTypingRef.current);
                    localTypingRef.current = setTimeout(() => {
                      sendConsultationTyping(appointmentId, false);
                    }, 3000);
                  }}
                  placeholder="Type your message..."
                  disabled={sending}
                />
              </label>
              <div>
                <button
                  type="submit"
                  className="booking-button booking-button-primary"
                  disabled={sending || draft.trim().length === 0}
                >
                  {sending ? "Sending..." : "Send Message"}
                </button>
              </div>
            </form>
          ) : (
            <p className="booking-notice">
              Messaging is currently closed for appointment status: {chat.appointmentStatus}.
            </p>
          )}
        </div>
      )}
    </section>
  );
}
