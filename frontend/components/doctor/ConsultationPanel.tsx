"use client";

import { apiGet, apiPost, apiPut } from "@/lib/api";
import type { ChatMessage, ConsultationNotes } from "@/lib/doctor-schedule";
import { useEffect, useState, type FormEvent } from "react";

const CHAT_REFRESH_MS = 5000;
const NOTE_MAX = 4000;
const MESSAGE_MAX = 1000;

interface ConsultationPanelProps {
    sessionId: number;
    appointmentId: number;
    isOnline: boolean;
    canSendMessages: boolean;
}

function errorText(err: unknown, fallback: string): string {
    return err instanceof Error ? err.message : fallback;
}

export default function ConsultationPanel({
    sessionId,
    appointmentId,
    isOnline,
    canSendMessages,
}: ConsultationPanelProps) {
    const base = `/doctor/sessions/${sessionId}/appointments/${appointmentId}`;

    const [notes, setNotes] = useState<ConsultationNotes | null>(null);
    const [diagnosis, setDiagnosis] = useState("");
    const [advice, setAdvice] = useState("");
    const [prescription, setPrescription] = useState("");
    const [notesStatus, setNotesStatus] = useState("");
    const [notesError, setNotesError] = useState("");
    const [savingNotes, setSavingNotes] = useState(false);

    const [messages, setMessages] = useState<ChatMessage[]>([]);
    const [chatError, setChatError] = useState("");
    const [draft, setDraft] = useState("");
    const [sending, setSending] = useState(false);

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

    // Refresh chat while the panel is open. Polling, not realtime: see the DR-04 notes.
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
        const timer = setInterval(load, CHAT_REFRESH_MS);
        return () => {
            cancelled = true;
            clearInterval(timer);
        };
    }, [base, isOnline]);

    async function saveNotes(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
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
            <h4>Consultation notes</h4>
            {notesError && <p role="alert" style={{ color: "#b91c1c" }}>{notesError}</p>}
            {!notes && !notesError && <p role="status">Loading notes...</p>}
            {notes && (
                <form onSubmit={saveNotes}>
                    <label>
                        Diagnosis
                        <textarea
                            value={diagnosis}
                            maxLength={NOTE_MAX}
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
                            onChange={(e) => setPrescription(e.target.value)}
                            rows={3}
                            style={{ display: "block", width: "100%" }}
                        />
                    </label>
                    <button type="submit" disabled={savingNotes}>Save notes</button>
                    {notesStatus && <span role="status" style={{ marginLeft: "8px" }}>{notesStatus}</span>}
                </form>
            )}

            {isOnline && (
                <>
                    <h4>Private chat</h4>
                    <p style={{ color: "#64748b", fontSize: "14px" }}>
                        Updates every few seconds. Messages are visible only to you and this patient.
                    </p>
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
                            onChange={(e) => setDraft(e.target.value)}
                            placeholder={canSendMessages ? "Type a message" : "Chat opens while the patient is in consultation"}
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
