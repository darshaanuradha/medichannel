"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  fetchChatMessages,
  fetchConsultationSummary,
  sendChatMessage,
  type CustomerChatHistory,
  type CustomerConsultationSummary,
} from "@/lib/booking-contract";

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

  const loadRoom = useCallback(async () => {
    try {
      const [summaryData, chatData] = await Promise.all([
        fetchConsultationSummary(appointmentId),
        fetchChatMessages(appointmentId),
      ]);
      setSummary(summaryData);
      setChat(chatData);
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to load consultation room.");
    } finally {
      setLoading(false);
    }
  }, [appointmentId]);

  useEffect(() => {
    void loadRoom();
    const intervalId = window.setInterval(() => {
      if (typeof document === "undefined" || document.visibilityState === "visible") {
        void loadRoom();
      }
    }, 5000);
    return () => window.clearInterval(intervalId);
  }, [loadRoom]);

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
      setDraft("");
      await loadRoom();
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
                  onChange={(e) => setDraft(e.target.value)}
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
