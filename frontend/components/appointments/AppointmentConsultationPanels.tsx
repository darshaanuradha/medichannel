"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import AppIcon, { StarRating } from "@/components/common/AppIcon";
import { ApiError } from "@/lib/api";
import {
    sendConsultationTyping,
    sharedRealtimeClient,
    subscribeConsultationMessages,
    subscribeConsultationTyping,
    subscribeSessionQueue,
    type RealtimeConnectionState,
} from "@/lib/realtime-client";
import {
    fetchAppointmentFeedback,
    fetchChatMessages,
    fetchConsultationSummary,
    sendChatMessage,
    submitAppointmentFeedback,
    type CustomerAppointment,
    type CustomerChatHistory,
    type CustomerConsultationSummary,
    type CustomerFeedback,
} from "@/lib/booking-contract";
import { formatDoctorDisplayName } from "@/lib/public-discovery";

export type AppointmentModalPanel =
    | { kind: "chat"; appointment: CustomerAppointment }
    | { kind: "summary"; appointment: CustomerAppointment }
    | { kind: "feedback"; appointment: CustomerAppointment };

interface AppointmentConsultationPanelsProps {
    panel: AppointmentModalPanel | null;
    onClose: () => void;
}

export default function AppointmentConsultationPanels({
    panel,
    onClose,
}: AppointmentConsultationPanelsProps) {
    useEffect(() => {
        if (!panel) {
            return;
        }
        function onKeyDown(event: KeyboardEvent) {
            if (event.key === "Escape") {
                onClose();
            }
        }
        window.addEventListener("keydown", onKeyDown);
        return () => window.removeEventListener("keydown", onKeyDown);
    }, [onClose, panel]);

    if (!panel) {
        return null;
    }

    return (
        <div
            className="modal-backdrop"
            role="dialog"
            aria-modal="true"
            onClick={(event) => {
                if (event.target === event.currentTarget) {
                    onClose();
                }
            }}
        >
            <div className="modal-card modal-card-wide">
                {panel.kind === "chat" && (
                    <ChatPanel
                        key={`chat-${panel.appointment.appointmentId}`}
                        appointment={panel.appointment}
                        onClose={onClose}
                    />
                )}
                {panel.kind === "summary" && (
                    <SummaryPanel
                        key={`summary-${panel.appointment.appointmentId}`}
                        appointment={panel.appointment}
                        onClose={onClose}
                    />
                )}
                {panel.kind === "feedback" && (
                    <FeedbackPanel
                        key={`feedback-${panel.appointment.appointmentId}`}
                        appointment={panel.appointment}
                        onClose={onClose}
                    />
                )}
            </div>
        </div>
    );
}

function ChatPanel({
    appointment,
    onClose,
}: {
    appointment: CustomerAppointment;
    onClose: () => void;
}) {
    const [chat, setChat] = useState<CustomerChatHistory | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [draft, setDraft] = useState("");
    const [sending, setSending] = useState(false);
    const [connectionState, setConnectionState] = useState<RealtimeConnectionState>(
        sharedRealtimeClient.getConnectionState(),
    );
    const [doctorTyping, setDoctorTyping] = useState(false);
    const typingResetRef = useRef<ReturnType<typeof setTimeout> | null>(null);
    const localTypingRef = useRef<ReturnType<typeof setTimeout> | null>(null);

    useEffect(() => {
        let active = true;

        async function refreshMessages() {
            try {
                const data = await fetchChatMessages(appointment.appointmentId);
                if (active) {
                    setChat(data);
                    setError("");
                }
            } catch (err) {
                if (active) {
                    setError(
                        err instanceof ApiError
                            ? err.message
                            : "Unable to load consultation chat messages.",
                    );
                }
            } finally {
                if (active) {
                    setLoading(false);
                }
            }
        }

        void refreshMessages();

        const unsubState = sharedRealtimeClient.onConnectionStateChange(setConnectionState);
        const unsubMessages = subscribeConsultationMessages(appointment.appointmentId, (incoming) => {
            if (!active) return;
            setChat((current) => {
                if (!current) return current;
                if (current.messages.some((m) => m.id === incoming.id)) return current;
                return {
                    ...current,
                    messages: [
                        ...current.messages,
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
        const unsubTyping = subscribeConsultationTyping(appointment.appointmentId, (event) => {
            if (!active || event.senderRole === "CUSTOMER") return;
            setDoctorTyping(event.typing);
            if (typingResetRef.current) clearTimeout(typingResetRef.current);
            if (event.typing) {
                typingResetRef.current = setTimeout(() => setDoctorTyping(false), 4000);
            }
        });
        const unsubQueue = subscribeSessionQueue(appointment.sessionId, (event) => {
            if (!active) return;
            if (event.updatedAppointmentId === appointment.appointmentId && event.updatedAppointmentStatus) {
                const nextStatus = event.updatedAppointmentStatus;
                setChat((current) =>
                    current
                        ? {
                              ...current,
                              appointmentStatus: nextStatus as CustomerChatHistory["appointmentStatus"],
                              canSendMessages: nextStatus === "IN_CONSULTATION",
                          }
                        : current,
                );
            } else if (event.sessionStatus === "COMPLETED" || event.sessionStatus === "CANCELLED") {
                setChat((current) =>
                    current
                        ? {
                              ...current,
                              canSendMessages: false,
                          }
                        : current,
                );
            }
        });

        const intervalId = window.setInterval(() => {
            if (typeof document === "undefined" || document.visibilityState === "visible") {
                void refreshMessages();
            }
        }, 15000);
        return () => {
            active = false;
            unsubState();
            unsubMessages();
            unsubTyping();
            unsubQueue();
            window.clearInterval(intervalId);
            if (typingResetRef.current) clearTimeout(typingResetRef.current);
            if (localTypingRef.current) clearTimeout(localTypingRef.current);
        };
    }, [appointment.appointmentId, appointment.sessionId]);

    async function handleSend(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        const trimmed = draft.trim();
        if (!trimmed || trimmed.length > 1000) {
            setError("Message must be between 1 and 1000 characters.");
            return;
        }
        setSending(true);
        setError("");
        try {
            const sent = await sendChatMessage(appointment.appointmentId, trimmed);
            sendConsultationTyping(appointment.appointmentId, false);
            setDraft("");
            setChat((current) => {
                if (!current) return current;
                if (current.messages.some((m) => m.id === sent.id)) return current;
                return { ...current, messages: [...current.messages, sent] };
            });
        } catch (err) {
            setError(
                err instanceof ApiError
                    ? err.message
                    : "Unable to send message right now.",
            );
        } finally {
            setSending(false);
        }
    }

    return (
        <div>
            <div className="modal-header">
                <div>
                    <h3>Consultation Chat · #{appointment.appointmentNumber}</h3>
                    <p className="doctor-meta">
                        {appointment.doctorName} · {appointment.specialisationName} ·{" "}
                        <strong>{connectionState === "connected" ? "Live" : connectionState}</strong>
                    </p>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: "8px" }}>
                    <Link
                        href={`/patient/appointments/${appointment.appointmentId}/consultation`}
                        className="link-button"
                    >
                        Full room
                    </Link>
                    <button
                        type="button"
                        className="modal-close"
                        onClick={onClose}
                        aria-label="Close consultation chat"
                    >
                        <AppIcon name="close" size={16} />
                    </button>
                </div>
            </div>

            {loading ? (
                <p className="discovery-status" role="status">Loading consultation messages...</p>
            ) : (
                <>
                    {chat && !chat.canSendMessages && (
                        <p className="booking-status-note" role="status">
                            This consultation chat is read-only ({chat.appointmentStatus.replace(/_/g, " ")}).
                        </p>
                    )}
                    {doctorTyping && (
                        <p role="status" style={{ color: "var(--primary)", fontSize: "13px", margin: "0 0 8px" }}>
                            Doctor is typing...
                        </p>
                    )}
                    <div className="chat-thread" aria-live="polite">
                        {!chat || chat.messages.length === 0 ? (
                            <p className="discovery-status">
                                No messages yet.{" "}
                                {chat?.canSendMessages
                                    ? "Send a message to begin your online consultation."
                                    : ""}
                            </p>
                        ) : (
                            chat.messages.map((msg) => (
                                <div
                                    key={msg.id}
                                    className={
                                        msg.ownMessage
                                            ? "chat-bubble chat-bubble-own"
                                            : "chat-bubble chat-bubble-doctor"
                                    }
                                >
                                    <div className="chat-meta">
                                        <strong>{msg.ownMessage ? "You" : appointment.doctorName}</strong>
                                        <span>{msg.sentAt.replace("T", " ").slice(0, 19)}</span>
                                    </div>
                                    <p>{msg.message}</p>
                                </div>
                            ))
                        )}
                    </div>

                    {error && (
                        <p className="auth-error" role="alert" style={{ marginTop: "8px" }}>
                            {error}
                        </p>
                    )}

                    {chat?.canSendMessages && (
                        <form className="chat-composer" onSubmit={handleSend}>
                            <textarea
                                rows={2}
                                maxLength={1000}
                                placeholder="Type your message to the doctor (max 1000 characters)..."
                                value={draft}
                                onChange={(event) => {
                                    const next = event.target.value;
                                    setDraft(next);
                                    sendConsultationTyping(appointment.appointmentId, next.trim().length > 0);
                                    if (localTypingRef.current) clearTimeout(localTypingRef.current);
                                    localTypingRef.current = setTimeout(() => {
                                        sendConsultationTyping(appointment.appointmentId, false);
                                    }, 3000);
                                }}
                                disabled={sending}
                            />
                            <div className="modal-actions">
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={sending || draft.trim().length === 0}
                                >
                                    {sending ? "Sending..." : "Send Message"}
                                </button>
                            </div>
                        </form>
                    )}
                </>
            )}
        </div>
    );
}

function SummaryPanel({
    appointment,
    onClose,
}: {
    appointment: CustomerAppointment;
    onClose: () => void;
}) {
    const [summary, setSummary] = useState<CustomerConsultationSummary | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    useEffect(() => {
        let active = true;
        fetchConsultationSummary(appointment.appointmentId)
            .then((data) => {
                if (active) {
                    setSummary(data);
                    setError("");
                }
            })
            .catch((err) => {
                if (active) {
                    setError(
                        err instanceof ApiError
                            ? err.message
                            : "Unable to load consultation summary.",
                    );
                }
            })
            .finally(() => {
                if (active) {
                    setLoading(false);
                }
            });
        return () => {
            active = false;
        };
    }, [appointment.appointmentId]);

    return (
        <div className="summary-printable">
            <div className="modal-header">
                <div>
                    <h3>Consultation Summary &amp; Prescription</h3>
                    <p className="doctor-meta">Lanka Care Hospital · MediChannel</p>
                </div>
                <button
                    type="button"
                    className="modal-close no-print"
                    onClick={onClose}
                    aria-label="Close consultation summary"
                >
                    <AppIcon name="close" size={16} />
                </button>
            </div>

            {loading ? (
                <p className="discovery-status" role="status">Loading consultation summary...</p>
            ) : error ? (
                <p className="auth-error" role="alert">{error}</p>
            ) : summary ? (
                <div className="session-detail-body">
                    <dl className="detail-grid">
                        <div><dt>Doctor</dt><dd>{formatDoctorDisplayName(summary.doctorName)}</dd></div>
                        <div><dt>Specialisation</dt><dd>{summary.specialisationName}</dd></div>
                        <div><dt>Date</dt><dd>{summary.sessionDate}</dd></div>
                        <div><dt>Appointment #</dt><dd>{summary.appointmentNumber}</dd></div>
                        <div><dt>Type</dt><dd>{summary.sessionType}</dd></div>
                        <div><dt>Booking Reference</dt><dd>{summary.bookingReference}</dd></div>
                    </dl>

                    {summary.reason && (
                        <div className="summary-block">
                            <h4>Reason for Visit</h4>
                            <p>{summary.reason}</p>
                        </div>
                    )}

                    {!summary.consultationRecorded ? (
                        <p className="discovery-status" role="status">
                            Clinical notes and prescription have not been recorded by the doctor yet.
                        </p>
                    ) : (
                        <>
                            <div className="summary-block">
                                <h4>Diagnosis</h4>
                                <p>{summary.diagnosis || "Not recorded"}</p>
                            </div>
                            <div className="summary-block">
                                <h4>Clinical Advice</h4>
                                <p>{summary.advice || "Not recorded"}</p>
                            </div>
                            <div className="summary-block">
                                <h4>Prescription</h4>
                                <p>{summary.prescription || "No prescription issued"}</p>
                            </div>
                        </>
                    )}

                    <div className="modal-actions no-print">
                        <button
                            type="button"
                            className="primary-button"
                            onClick={() => window.print()}
                        >
                            Print Summary
                        </button>
                        <button type="button" className="secondary-button" onClick={onClose}>
                            Close
                        </button>
                    </div>
                </div>
            ) : null}
        </div>
    );
}

function FeedbackPanel({
    appointment,
    onClose,
}: {
    appointment: CustomerAppointment;
    onClose: () => void;
}) {
    const [existing, setExisting] = useState<CustomerFeedback | null>(null);
    const [loading, setLoading] = useState(true);
    const [rating, setRating] = useState(5);
    const [comment, setComment] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [error, setError] = useState("");

    useEffect(() => {
        let active = true;
        fetchAppointmentFeedback(appointment.appointmentId)
            .then((data) => {
                if (active) {
                    setExisting(data);
                    setError("");
                }
            })
            .catch((err) => {
                if (active) {
                    setError(
                        err instanceof ApiError
                            ? err.message
                            : "Unable to load feedback status.",
                    );
                }
            })
            .finally(() => {
                if (active) {
                    setLoading(false);
                }
            });
        return () => {
            active = false;
        };
    }, [appointment.appointmentId]);

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setSubmitting(true);
        setError("");
        try {
            const saved = await submitAppointmentFeedback(
                appointment.appointmentId,
                rating,
                comment,
            );
            setExisting(saved);
        } catch (err) {
            setError(
                err instanceof ApiError
                    ? err.message
                    : "Unable to submit feedback right now.",
            );
        } finally {
            setSubmitting(false);
        }
    }

    return (
        <div>
            <div className="modal-header">
                <div>
                    <h3>Consultation Feedback · #{appointment.appointmentNumber}</h3>
                    <p className="doctor-meta">{formatDoctorDisplayName(appointment.doctorName)}</p>
                </div>
                <button
                    type="button"
                    className="modal-close"
                    onClick={onClose}
                    aria-label="Close feedback modal"
                >
                    <AppIcon name="close" size={16} />
                </button>
            </div>

            {loading ? (
                <p className="discovery-status" role="status">Loading feedback...</p>
            ) : existing ? (
                <div className="session-detail-body">
                    <p className="auth-success" role="status">
                        Thank you! Your feedback has been recorded.
                    </p>
                    <dl className="detail-grid">
                        <div><dt>Rating</dt><dd><StarRating rating={existing.rating} size={15} showLabel /></dd></div>
                        <div><dt>Moderation Status</dt><dd>{existing.status}</dd></div>
                    </dl>
                    {existing.comment && (
                        <div className="summary-block">
                            <h4>Your Comment</h4>
                            <p>{existing.comment}</p>
                        </div>
                    )}
                    <div className="modal-actions">
                        <button type="button" className="secondary-button" onClick={onClose}>
                            Close
                        </button>
                    </div>
                </div>
            ) : (
                <form className="auth-form" onSubmit={handleSubmit}>
                    <div className="auth-field">
                        <label htmlFor="feedback-rating">Rating (1 to 5)</label>
                        <select
                            id="feedback-rating"
                            value={rating}
                            onChange={(event) => setRating(Number(event.target.value))}
                            disabled={submitting}
                        >
                            <option value={5}>5 — Excellent</option>
                            <option value={4}>4 — Good</option>
                            <option value={3}>3 — Average</option>
                            <option value={2}>2 — Fair</option>
                            <option value={1}>1 — Poor</option>
                        </select>
                    </div>
                    <div className="auth-field">
                        <label htmlFor="feedback-comment">Comment (optional)</label>
                        <textarea
                            id="feedback-comment"
                            rows={3}
                            maxLength={1000}
                            placeholder="Share your experience with the consultation..."
                            value={comment}
                            onChange={(event) => setComment(event.target.value)}
                            disabled={submitting}
                        />
                    </div>
                    {error && (
                        <p className="auth-error" role="alert">{error}</p>
                    )}
                    <div className="modal-actions">
                        <button
                            type="submit"
                            className="primary-button"
                            disabled={submitting}
                        >
                            {submitting ? "Submitting..." : "Submit Feedback"}
                        </button>
                        <button
                            type="button"
                            className="secondary-button"
                            onClick={onClose}
                            disabled={submitting}
                        >
                            Cancel
                        </button>
                    </div>
                </form>
            )}
        </div>
    );
}
