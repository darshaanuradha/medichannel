"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError, apiGet, apiPost } from "@/lib/api";
import {
  MAX_CHAT_MESSAGE_LENGTH,
  validateChatMessage,
} from "@/lib/consultation-room";
import type {
  ConsultationChatMessage,
  CustomerConsultationRoom,
} from "@/lib/consultation-room";
import { formatSessionTime } from "@/lib/public-discovery";

interface ConsultationRoomViewProps {
  appointmentId: number;
}

export default function ConsultationRoomView({
  appointmentId,
}: ConsultationRoomViewProps) {
  const [room, setRoom] = useState<CustomerConsultationRoom | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [connectionState, setConnectionState] = useState<"connected" | "reconnecting">("connected");
  const [reloadNonce, setReloadNonce] = useState(0);

  const [draftMessage, setDraftMessage] = useState("");
  const [messageError, setMessageError] = useState("");
  const [sending, setSending] = useState(false);

  const threadEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    let cancelled = false;
    async function loadRoom() {
      try {
        const data = await apiGet<CustomerConsultationRoom>(
          `/appointments/me/${appointmentId}/consultation`,
        );
        if (!cancelled) {
          setRoom(data);
          setLoadError("");
          setConnectionState("connected");
        }
      } catch (requestError) {
        if (!cancelled) {
          if (requestError instanceof ApiRequestError && requestError.status >= 500) {
            setConnectionState("reconnecting");
          }
          setLoadError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load consultation room.",
          );
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void loadRoom();
    return () => {
      cancelled = true;
    };
  }, [appointmentId, reloadNonce]);

  const shouldPoll = Boolean(
    room && (room.roomStatus === "OPEN" || room.roomStatus === "NOT_STARTED"),
  );

  useEffect(() => {
    if (!shouldPoll) {
      return;
    }
    const intervalMs = room?.roomStatus === "OPEN" ? 3_000 : 8_000;
    const timer = window.setInterval(() => {
      setReloadNonce((current) => current + 1);
    }, intervalMs);
    return () => window.clearInterval(timer);
  }, [shouldPoll, room?.roomStatus]);

  useEffect(() => {
    if (room?.messages.length) {
      threadEndRef.current?.scrollIntoView({ behavior: "smooth" });
    }
  }, [room?.messages.length]);

  async function handleSendMessage(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setMessageError("");

    const validationError = validateChatMessage(draftMessage);
    if (validationError) {
      setMessageError(validationError);
      return;
    }

    setSending(true);
    try {
      const saved = await apiPost<ConsultationChatMessage>(
        `/appointments/me/${appointmentId}/consultation/messages`,
        { content: draftMessage.trim() },
      );
      setDraftMessage("");
      setRoom((current) =>
        current
          ? { ...current, messages: [...current.messages, saved] }
          : current,
      );
    } catch (requestError) {
      setMessageError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to send message. Please try again.",
      );
    } finally {
      setSending(false);
    }
  }

  function handleRetry() {
    setLoading(true);
    setLoadError("");
    setReloadNonce((current) => current + 1);
  }

  if (loading && !room) {
    return (
      <section className="consultation-card" role="status">
        <p className="discovery-status">Connecting to your private consultation room...</p>
      </section>
    );
  }

  if (loadError && !room) {
    return (
      <section className="consultation-card" role="alert">
        <p className="auth-error">{loadError}</p>
        <div className="profile-actions">
          <button type="button" className="primary-button" onClick={handleRetry}>
            Try Again
          </button>
          <Link href="/patient/appointments" className="secondary-button">
            Back to Appointments
          </Link>
        </div>
      </section>
    );
  }

  if (!room) {
    return null;
  }

  return (
    <section className="consultation-card" aria-label="Private online consultation room">
      <div className="consultation-room-header">
        <div>
          <div className="appointment-title-row">
            <h3>{room.doctorName}</h3>
            <span className="spec-badge">{room.specialisationName}</span>
            <span className="type-badge type-online">ONLINE</span>
          </div>
          <p className="doctor-meta">
            Ref: <strong>{room.bookingReference}</strong> · {room.sessionDate} ·{" "}
            {formatSessionTime(room.startTime)} – {formatSessionTime(room.endTime)}
          </p>
        </div>

        <div className="appointment-badges">
          <span
            className={
              room.roomStatus === "OPEN"
                ? connectionState === "connected"
                  ? "availability-badge availability-open"
                  : "status-badge status-arrived"
                : room.roomStatus === "ENDED"
                  ? "status-badge status-completed"
                  : "status-badge status-booked"
            }
            role="status"
          >
            {room.roomStatus === "OPEN"
              ? connectionState === "connected"
                ? "Live · Connected"
                : "Reconnecting..."
              : room.roomStatus === "ENDED"
                ? "Ended · Read-Only"
                : "Waiting for Doctor"}
          </span>
          <Link href="/patient/appointments" className="secondary-button">
            Back
          </Link>
        </div>
      </div>

      {room.roomStatus === "NOT_STARTED" ? (
        <div className="discovery-state-card" role="status">
          <h4>Waiting for {room.doctorName} to start your consultation</h4>
          <p className="discovery-status">
            Per BR-09, your private consultation room opens only when your doctor begins this
            appointment. This screen checks automatically every few seconds.
          </p>
          <button
            type="button"
            className="secondary-button"
            onClick={() => setReloadNonce((current) => current + 1)}
          >
            Check Now
          </button>
        </div>
      ) : (
        <>
          <div className="chat-thread" aria-live="polite">
            {room.messages.length === 0 ? (
              <p className="discovery-status">
                Consultation room is open. Your private encrypted messages with {room.doctorName}{" "}
                will appear here.
              </p>
            ) : (
              room.messages.map((message) => (
                <div
                  key={message.messageId}
                  className={
                    message.fromCurrentUser
                      ? "chat-bubble chat-bubble-own"
                      : "chat-bubble chat-bubble-other"
                  }
                >
                  <div className="chat-bubble-meta">
                    <strong>{message.senderLabel}</strong>
                    <span>{formatTimestamp(message.sentAt)}</span>
                  </div>
                  <p className="chat-bubble-text">{message.content}</p>
                </div>
              ))
            )}
            <div ref={threadEndRef} />
          </div>

          {room.canSendMessages ? (
            <form className="chat-composer" onSubmit={handleSendMessage} noValidate>
              <label htmlFor="consultation-message-input" className="sr-only">
                Message
              </label>
              <textarea
                id="consultation-message-input"
                name="content"
                rows={3}
                maxLength={MAX_CHAT_MESSAGE_LENGTH + 20}
                placeholder={`Write a private message to ${room.doctorName}...`}
                value={draftMessage}
                onChange={(event) => {
                  setDraftMessage(event.target.value);
                  if (messageError) {
                    setMessageError("");
                  }
                }}
                aria-invalid={Boolean(messageError)}
                aria-describedby={
                  messageError ? "consultation-message-error consultation-message-hint" : "consultation-message-hint"
                }
                className={messageError ? "input-invalid" : undefined}
              />
              <div className="chat-composer-footer">
                <span id="consultation-message-hint" className="auth-hint">
                  {draftMessage.trim().length}/{MAX_CHAT_MESSAGE_LENGTH} characters · AES-256-GCM
                  encrypted at rest
                </span>
                <button
                  type="submit"
                  className="primary-button"
                  disabled={sending || draftMessage.trim().length === 0}
                >
                  {sending ? "Sending..." : "Send Message"}
                </button>
              </div>
              {messageError && (
                <p id="consultation-message-error" className="auth-field-error" role="alert">
                  {messageError}
                </p>
              )}
            </form>
          ) : (
            <div className="readonly-banner" role="status">
              This consultation has ended. Chat history is preserved in read-only mode.
            </div>
          )}
        </>
      )}
    </section>
  );
}

function formatTimestamp(iso: string): string {
  const parsed = new Date(iso);
  if (Number.isNaN(parsed.getTime())) {
    return iso;
  }
  return parsed.toLocaleTimeString("en-LK", {
    timeZone: "Asia/Colombo",
    hour: "2-digit",
    minute: "2-digit",
  });
}
