"use client";

import AppIcon from "@/components/common/AppIcon";
import { apiGet, apiPost, apiPut } from "@/lib/api";
import type { ChatMessage, ConsultationNoteRevision, ConsultationNotes } from "@/lib/doctor-schedule";
import {
    sendConsultationTyping,
    sharedRealtimeClient,
    subscribeConsultationMessages,
    subscribeConsultationTyping,
    type RealtimeConnectionState,
} from "@/lib/realtime-client";
import { useEffect, useRef, useState, type FormEvent } from "react";

const CHAT_REFRESH_MS = 5000;
const NOTE_MAX = 4000;
const MESSAGE_MAX = 1000;

interface ConsultationPanelProps {
    sessionId: number;
    appointmentId: number;
    isOnline: boolean;
    canSendMessages: boolean;
    patientName?: string | null;
    patientReason?: string | null;
    onClose?: () => void;
}

function errorText(err: unknown, fallback: string): string {
    return err instanceof Error ? err.message : fallback;
}

export default function ConsultationPanel({
    sessionId,
    appointmentId,
    isOnline,
    canSendMessages,
    patientName,
    patientReason,
    onClose,
}: ConsultationPanelProps) {
    const base = `/doctor/sessions/${sessionId}/appointments/${appointmentId}`;

    const [notes, setNotes] = useState<ConsultationNotes | null>(null);
    const [diagnosis, setDiagnosis] = useState("");
    const [advice, setAdvice] = useState("");
    const [prescription, setPrescription] = useState("");
    const [notesStatus, setNotesStatus] = useState("");
    const [notesError, setNotesError] = useState("");
    const [savingNotes, setSavingNotes] = useState(false);
    const [history, setHistory] = useState<ConsultationNoteRevision[] | null>(null);
    const [historyOpen, setHistoryOpen] = useState(false);
    const [historyError, setHistoryError] = useState("");

    const [messages, setMessages] = useState<ChatMessage[]>([]);
    const [chatError, setChatError] = useState("");
    const [draft, setDraft] = useState("");
    const [sending, setSending] = useState(false);
    const [connectionState, setConnectionState] = useState<RealtimeConnectionState>(
        sharedRealtimeClient.getConnectionState(),
    );
    const [patientTyping, setPatientTyping] = useState(false);
    const typingResetRef = useRef<ReturnType<typeof setTimeout> | null>(null);
    const localTypingRef = useRef<ReturnType<typeof setTimeout> | null>(null);

    // Load notes once per appointment. The form is filled from the server copy.
    useEffect(() => {
        let cancelled = false;
        apiGet<ConsultationNotes>(`${base}/consultation`)
            .then((data) => {
                if (cancelled) return;
                setNotes(data);
                setDiagnosis(data.diagnosis ?? "");
                setAdvice(data.advice ?? "");
                setPrescription(data.prescription ?? "");
            })
            .catch((err: unknown) => {
                if (!cancelled) setNotesError(errorText(err, "Could not load consultation notes"));
            });
        return () => {
            cancelled = true;
        };
    }, [base]);

    // Live STOMP subscription for online chat + typing indicator, with fallback refresh.
    useEffect(() => {
        if (!isOnline) return;
        let cancelled = false;
        function load() {
            apiGet<ChatMessage[]>(`${base}/messages`)
                .then((data) => {
                    if (!cancelled) {
                        setMessages(data);
                        setChatError("");
                    }
                })
                .catch((err: unknown) => {
                    if (!cancelled) setChatError(errorText(err, "Could not load messages"));
                });
        }
        load();
        const unsubState = sharedRealtimeClient.onConnectionStateChange(setConnectionState);
        const unsubMessages = subscribeConsultationMessages(appointmentId, (incoming) => {
            if (cancelled) return;
            setMessages((prev) => {
                if (prev.some((m) => m.id === incoming.id)) return prev;
                return [
                    ...prev,
                    {
                        id: incoming.id,
                        sentAt: incoming.sentAt,
                        mine: incoming.senderRole === "DOCTOR",
                        message: incoming.message,
                    },
                ];
            });
            if (incoming.senderRole !== "DOCTOR") {
                setPatientTyping(false);
            }
        });
        const unsubTyping = subscribeConsultationTyping(appointmentId, (event) => {
            if (cancelled || event.senderRole === "DOCTOR") return;
            setPatientTyping(event.typing);
            if (typingResetRef.current) clearTimeout(typingResetRef.current);
            if (event.typing) {
                typingResetRef.current = setTimeout(() => setPatientTyping(false), 4000);
            }
        });
        const timer = setInterval(load, CHAT_REFRESH_MS * 3);
        return () => {
            cancelled = true;
            unsubState();
            unsubMessages();
            unsubTyping();
            clearInterval(timer);
            if (typingResetRef.current) clearTimeout(typingResetRef.current);
            if (localTypingRef.current) clearTimeout(localTypingRef.current);
        };
    }, [appointmentId, base, isOnline]);

    async function loadHistory() {
        setHistoryError("");
        try {
            setHistory(await apiGet<ConsultationNoteRevision[]>(`${base}/consultation/history`));
        } catch (err: unknown) {
            setHistoryError(errorText(err, "Earlier versions could not be loaded"));
        }
    }

    async function toggleHistory() {
        const open = !historyOpen;
        setHistoryOpen(open);
        if (open) await loadHistory();
    }

    const canEditNotes = canSendMessages && !notes?.endedAt;

    async function saveNotes(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (!canEditNotes) {
            return;
        }
        setSavingNotes(true);
        setNotesError("");
        setNotesStatus("");
        try {
            const saved = await apiPut<ConsultationNotes>(`${base}/consultation`, {
                diagnosis: diagnosis.trim() || null,
                advice: advice.trim() || null,
                prescription: prescription.trim() || null,
            });
            setNotes(saved);
            setNotesStatus("Notes saved.");
            if (historyOpen) await loadHistory();
        } catch (err: unknown) {
            setNotesError(errorText(err, "Notes could not be saved"));
        } finally {
            setSavingNotes(false);
        }
    }

    async function sendMessage(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        const text = draft.trim();
        if (!text) return;
        setSending(true);
        setChatError("");
        try {
            await apiPost(`${base}/messages`, { message: text });
        } catch (err: unknown) {
            setChatError(errorText(err, "Message could not be sent"));
            setSending(false);
            return;
        }
        // The message is saved, so clear the draft before refreshing. A failed refresh must not look like a failed send.
        sendConsultationTyping(appointmentId, false);
        setDraft("");
        setSending(false);
        try {
            setMessages(await apiGet<ChatMessage[]>(`${base}/messages`));
        } catch (err: unknown) {
            setChatError(errorText(err, "Message sent, but the chat could not be refreshed"));
        }
    }

    return (
        <section className="doc-consult-panel" aria-label="Consultation">
            <div className="doc-consult-head">
                <div className="doc-consult-title-row">
                    <span className="doc-consult-icon" aria-hidden="true">
                        <AppIcon name="stethoscope" size={18} />
                    </span>
                    <div>
                        <span className="doc-card-kicker">
                            Encrypted Clinical Record · {isOnline ? "Online Visit" : "In-Clinic Visit"}
                        </span>
                        <h4>Consultation notes{patientName ? ` — ${patientName}` : ""}</h4>
                    </div>
                </div>

                <div className="doc-consult-head-right">
                    <span className={`doc-badge ${canEditNotes ? "doc-badge-live" : "doc-badge-muted"}`}>
                        {canEditNotes && <span className="doc-live-dot" aria-hidden="true" />}
                        <span>{canEditNotes ? "Active Consultation" : "Read-only"}</span>
                    </span>
                    {onClose && (
                        <button
                            type="button"
                            className="modal-close"
                            onClick={onClose}
                            aria-label="Close consultation panel"
                        >
                            <AppIcon name="close" size={16} />
                        </button>
                    )}
                </div>
            </div>

            {patientReason && (
                <div className="doc-reason-banner">
                    <span className="doc-reason-label">Patient&apos;s Reason for Visit</span>
                    <p>{patientReason}</p>
                </div>
            )}

            <div className={isOnline ? "doc-consult-grid doc-consult-grid-split" : "doc-consult-grid"}>
                {/* Clinical Notes Column */}
                <div className="doc-notes-col">
                    {notesError && (
                        <div className="doc-alert doc-alert-danger" role="alert">
                            <AppIcon name="alert-triangle" size={16} />
                            <span>{notesError}</span>
                        </div>
                    )}

                    {!notes && !notesError && (
                        <p className="doc-status-msg" role="status">Loading notes...</p>
                    )}

                    {notes && !canEditNotes && (
                        <div className="doc-alert doc-alert-info" role="status">
                            <AppIcon name="shield-check" size={16} />
                            <span>
                                This consultation has ended. Consultation notes and chat are now read-only.
                            </span>
                        </div>
                    )}

                    {notes && (
                        <form className="doc-notes-form" onSubmit={saveNotes}>
                            <div className="doc-notes-fields">
                                <label className="doc-field">
                                    <span className="doc-field-head">
                                        <span>Diagnosis</span>
                                        <small className="tabular-nums">{diagnosis.length} / {NOTE_MAX}</small>
                                    </span>
                                    <textarea
                                        value={diagnosis}
                                        maxLength={NOTE_MAX}
                                        readOnly={!canEditNotes}
                                        disabled={!canEditNotes || savingNotes}
                                        onChange={(e) => setDiagnosis(e.target.value)}
                                        placeholder="Enter clinical findings and primary diagnosis..."
                                        rows={3}
                                    />
                                </label>

                                <label className="doc-field">
                                    <span className="doc-field-head">
                                        <span>Advice</span>
                                        <small className="tabular-nums">{advice.length} / {NOTE_MAX}</small>
                                    </span>
                                    <textarea
                                        value={advice}
                                        maxLength={NOTE_MAX}
                                        readOnly={!canEditNotes}
                                        disabled={!canEditNotes || savingNotes}
                                        onChange={(e) => setAdvice(e.target.value)}
                                        placeholder="Enter follow-up care, lifestyle guidance, or lab tests..."
                                        rows={3}
                                    />
                                </label>

                                <label className="doc-field">
                                    <span className="doc-field-head">
                                        <span>Prescription</span>
                                        <small className="tabular-nums">{prescription.length} / {NOTE_MAX}</small>
                                    </span>
                                    <textarea
                                        value={prescription}
                                        maxLength={NOTE_MAX}
                                        readOnly={!canEditNotes}
                                        disabled={!canEditNotes || savingNotes}
                                        onChange={(e) => setPrescription(e.target.value)}
                                        placeholder="Enter medications, dosage, frequency, and duration..."
                                        rows={3}
                                    />
                                </label>
                            </div>

                            <div className="doc-notes-actions">
                                <div className="doc-btn-group">
                                    {canEditNotes && (
                                        <button
                                            type="submit"
                                            className="doc-btn doc-btn-primary"
                                            disabled={savingNotes}
                                        >
                                            <AppIcon name="check-circle" size={15} />
                                            <span>{savingNotes ? "Saving..." : "Save notes"}</span>
                                        </button>
                                    )}
                                    <button
                                        type="button"
                                        className="doc-btn doc-btn-outline"
                                        aria-expanded={historyOpen}
                                        onClick={toggleHistory}
                                    >
                                        <AppIcon name="history" size={15} />
                                        <span>{historyOpen ? "Hide earlier versions" : "Show earlier versions"}</span>
                                    </button>
                                </div>

                                {notesStatus && (
                                    <span className="doc-save-status" role="status">
                                        <AppIcon name="check-circle" size={14} />
                                        <span>{notesStatus}</span>
                                    </span>
                                )}
                            </div>
                        </form>
                    )}

                    {notes && historyOpen && (
                        <div className="doc-history-box">
                            <div className="doc-history-head">
                                <AppIcon name="history" size={15} />
                                <h5>Revision History</h5>
                            </div>
                            {historyError && (
                                <div className="doc-alert doc-alert-danger" role="alert">
                                    <AppIcon name="alert-triangle" size={15} />
                                    <span>{historyError}</span>
                                </div>
                            )}
                            {history && history.length === 0 && (
                                <p className="doc-history-empty">No earlier saved versions yet.</p>
                            )}
                            {history && history.length > 0 && (
                                <ol className="doc-history-list" aria-label="Earlier versions of the notes">
                                    {history.map((rev) => (
                                        <li key={rev.id} className="doc-history-item">
                                            <div className="doc-history-meta">
                                                <span className="doc-history-author">
                                                    {rev.editedByMe ? "Edited by you" : "Edited by another doctor"}
                                                </span>
                                                <time className="tabular-nums">
                                                    {new Date(rev.editedAt).toLocaleString()}
                                                </time>
                                            </div>
                                            <dl className="doc-history-fields">
                                                <div>
                                                    <dt>Diagnosis</dt>
                                                    <dd>{rev.diagnosis ?? "—"}</dd>
                                                </div>
                                                <div>
                                                    <dt>Advice</dt>
                                                    <dd>{rev.advice ?? "—"}</dd>
                                                </div>
                                                <div>
                                                    <dt>Prescription</dt>
                                                    <dd>{rev.prescription ?? "—"}</dd>
                                                </div>
                                            </dl>
                                        </li>
                                    ))}
                                </ol>
                            )}
                        </div>
                    )}
                </div>

                {/* Private Online Chat Column */}
                {isOnline && (
                    <div className="doc-chat-col">
                        <div className="doc-chat-head">
                            <div>
                                <h5>Private Consultation Chat</h5>
                                <p>Encrypted and visible only to you and this patient.</p>
                            </div>
                            <span
                                className={`doc-badge ${connectionState === "connected" ? "doc-badge-live" : "doc-badge-warning"}`}
                            >
                                {connectionState === "connected" && (
                                    <span className="doc-live-dot" aria-hidden="true" />
                                )}
                                <span>{connectionState === "connected" ? "Live" : connectionState}</span>
                            </span>
                        </div>

                        {chatError && (
                            <div className="doc-alert doc-alert-danger" role="alert">
                                <AppIcon name="alert-triangle" size={15} />
                                <span>{chatError}</span>
                            </div>
                        )}

                        <ul className="doc-chat-feed" aria-label="Chat messages">
                            {messages.length === 0 && (
                                <li className="doc-chat-empty">
                                    No messages yet. Start the conversation below.
                                </li>
                            )}
                            {messages.map((m) => (
                                <li
                                    key={m.id}
                                    className={m.mine ? "doc-chat-msg doc-chat-msg-mine" : "doc-chat-msg doc-chat-msg-theirs"}
                                >
                                    <div className="doc-chat-bubble">
                                        <span className="doc-chat-sender">{m.mine ? "You" : (patientName ?? "Patient")}</span>
                                        <p>{m.message}</p>
                                        <time className="tabular-nums">
                                            {new Date(m.sentAt).toLocaleTimeString([], {
                                                hour: "2-digit",
                                                minute: "2-digit",
                                            })}
                                        </time>
                                    </div>
                                </li>
                            ))}
                        </ul>

                        {patientTyping && (
                            <p className="doc-typing-pill" role="status">
                                Patient is typing...
                            </p>
                        )}

                        <form className="doc-chat-composer" onSubmit={sendMessage}>
                            <input
                                aria-label="Message to patient"
                                value={draft}
                                maxLength={MESSAGE_MAX}
                                disabled={!canSendMessages || sending}
                                onChange={(e) => {
                                    setDraft(e.target.value);
                                    if (canSendMessages) {
                                        sendConsultationTyping(appointmentId, e.target.value.trim().length > 0);
                                        if (localTypingRef.current) clearTimeout(localTypingRef.current);
                                        localTypingRef.current = setTimeout(() => {
                                            sendConsultationTyping(appointmentId, false);
                                        }, 3000);
                                    }
                                }}
                                placeholder={canSendMessages ? "Type a private message to the patient..." : "Consultation ended — chat is read-only"}
                            />
                            <button
                                type="submit"
                                className="doc-btn doc-btn-primary"
                                disabled={!canSendMessages || sending || !draft.trim()}
                            >
                                <AppIcon name="send" size={14} />
                                <span>{sending ? "Sending" : "Send"}</span>
                            </button>
                        </form>
                    </div>
                )}
            </div>
        </section>
    );
}
