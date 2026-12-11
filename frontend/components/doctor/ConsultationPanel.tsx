"use client";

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
        <section aria-label="Consultation" style={{ marginTop: "16px" }}>
            <h4>Consultation notes{patientName ? ` — ${patientName}` : ""}</h4>
            {patientReason && (
                <div
                    style={{
                        marginBottom: "12px",
                        padding: "10px 12px",
                        borderRadius: "8px",
                        background: "#f8fafc",
                        border: "1px solid #e2e8f0",
                    }}
                >
                    <strong style={{ fontSize: "13px", color: "#334155" }}>Reason for visit:</strong>
                    <p style={{ margin: "4px 0 0", color: "#0f172a" }}>{patientReason}</p>
                </div>
            )}
            {notesError && <p role="alert" style={{ color: "#b91c1c" }}>{notesError}</p>}
            {!notes && !notesError && <p role="status">Loading notes...</p>}
            {notes && !canEditNotes && (
                <p role="status" style={{ color: "#475569", fontSize: "14px", marginBottom: "10px" }}>
                    This consultation has ended. Consultation notes and chat are now read-only.
                </p>
            )}
            {notes && (
                <form onSubmit={saveNotes}>
                    <label>
                        Diagnosis
                        <textarea
                            value={diagnosis}
                            maxLength={NOTE_MAX}
                            readOnly={!canEditNotes}
                            disabled={!canEditNotes || savingNotes}
                            onChange={(e) => setDiagnosis(e.target.value)}
                            rows={3}
                            style={{ display: "block", width: "100%" }}
                        />
                    </label>
                    <label>
                        Advice
                        <textarea
                            value={advice}
                            maxLength={NOTE_MAX}
                            readOnly={!canEditNotes}
                            disabled={!canEditNotes || savingNotes}
                            onChange={(e) => setAdvice(e.target.value)}
                            rows={3}
                            style={{ display: "block", width: "100%" }}
                        />
                    </label>
                    <label>
                        Prescription
                        <textarea
                            value={prescription}
                            maxLength={NOTE_MAX}
                            readOnly={!canEditNotes}
                            disabled={!canEditNotes || savingNotes}
                            onChange={(e) => setPrescription(e.target.value)}
                            rows={3}
                            style={{ display: "block", width: "100%" }}
                        />
                    </label>
                    {canEditNotes && (
                        <button type="submit" disabled={savingNotes}>Save notes</button>
                    )}
                    {notesStatus && <span role="status" style={{ marginLeft: "8px" }}>{notesStatus}</span>}
                </form>
            )}
            {notes && (
                <div style={{ marginTop: "12px" }}>
                    <button type="button" aria-expanded={historyOpen} onClick={toggleHistory}>
                        {historyOpen ? "Hide earlier versions" : "Show earlier versions"}
                    </button>
                    {historyOpen && historyError && (
                        <p role="alert" style={{ color: "#b91c1c" }}>{historyError}</p>
                    )}
                    {historyOpen && history && history.length === 0 && (
                        <p style={{ color: "#64748b" }}>No saved versions yet.</p>
                    )}
                    {historyOpen && history && history.length > 0 && (
                        <ol aria-label="Earlier versions of the notes" style={{ paddingLeft: "18px" }}>
                            {history.map((rev) => (
                                <li key={rev.id} style={{ marginBottom: "10px" }}>
                                    <small style={{ color: "#64748b" }}>
                                        {new Date(rev.editedAt).toLocaleString()} · {rev.editedByMe ? "You" : "Another doctor"}
                                    </small>
                                    <div>Diagnosis: {rev.diagnosis ?? "—"}</div>
                                    <div>Advice: {rev.advice ?? "—"}</div>
                                    <div>Prescription: {rev.prescription ?? "—"}</div>
                                </li>
                            ))}
                        </ol>
                    )}
                </div>
            )}

            {isOnline && (
                <>
                    <h4>Private chat</h4>
                    <p style={{ color: "#64748b", fontSize: "14px" }}>
                        Connection: <strong>{connectionState === "connected" ? "Live" : connectionState}</strong> · Messages are encrypted and visible only to you and this patient.
                    </p>
                    {patientTyping && (
                        <p role="status" style={{ color: "var(--primary)", fontSize: "13px" }}>
                            Patient is typing...
                        </p>
                    )}
                    {chatError && <p role="alert" style={{ color: "#b91c1c" }}>{chatError}</p>}
                    <ul aria-label="Chat messages" style={{ listStyle: "none", padding: 0 }}>
                        {messages.length === 0 && <li style={{ color: "#64748b" }}>No messages yet.</li>}
                        {messages.map((m) => (
                            <li key={m.id} style={{ marginBottom: "6px" }}>
                                <strong>{m.mine ? "You" : "Patient"}:</strong>{" "}
                                <span>{m.message}</span>{" "}
                                <small style={{ color: "#64748b" }}>{new Date(m.sentAt).toLocaleTimeString()}</small>
                            </li>
                        ))}
                    </ul>
                    <form onSubmit={sendMessage}>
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
                            placeholder={canSendMessages ? "Type a message" : "Consultation ended — chat is read-only"}
                            style={{ width: "70%" }}
                        />
                        <button type="submit" disabled={!canSendMessages || sending || !draft.trim()}>
                            Send
                        </button>
                    </form>
                </>
            )}
        </section>
    );
}
