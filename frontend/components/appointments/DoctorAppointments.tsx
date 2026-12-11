"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import { ApiError } from "@/lib/api";
import {
    fetchDoctorQueue,
    type AppointmentStatus,
    type DoctorQueueItem,
    type PageResponse,
    updateDoctorAppointmentStatus,
} from "@/lib/booking-contract";

export function allowedDoctorStatusActions(
    appointment: Pick<DoctorQueueItem, "status" | "sessionType">,
): AppointmentStatus[] {
    if (appointment.status === "IN_CONSULTATION") {
        return ["COMPLETED"];
    }
    if (appointment.status === "ARRIVED" && appointment.sessionType === "PHYSICAL") {
        return ["IN_CONSULTATION", "NO_SHOW"];
    }
    if (appointment.status === "BOOKED") {
        return appointment.sessionType === "ONLINE"
            ? ["IN_CONSULTATION", "NO_SHOW"]
            : ["NO_SHOW"];
    }
    return [];
}

function safeQueueError(error: unknown): { message: string; unauthorized: boolean } {
    if (error instanceof ApiError) {
        if (error.status === 401) {
            return { message: "Your session has expired. Sign in again.", unauthorized: true };
        }
        if (error.status === 400) {
            return { message: "Enter a valid session ID and try again.", unauthorized: false };
        }
        if (error.status === 403) {
            return { message: "You do not have permission to access this queue.", unauthorized: false };
        }
        if (error.status === 404) {
            return { message: "The session or appointment was not found, or the session is not assigned to your doctor account.", unauthorized: false };
        }
        if (error.status === 409) {
            return { message: "That appointment can no longer be moved to the selected status. Refresh the queue and try again.", unauthorized: false };
        }
        if (error.status === 503 || error.status === 502) {
            return { message: "The appointment service is temporarily unavailable. Please try again.", unauthorized: false };
        }
    }
    return {
        message: "A network error occurred. Check the connection and try again.",
        unauthorized: false,
    };
}

function statusLabel(status: AppointmentStatus): string {
    return status.replace(/_/g, " ");
}

function statusTone(status: AppointmentStatus): "active" | "complete" | "attention" | "neutral" {
    if (status === "IN_CONSULTATION") {
        return "active";
    }
    if (status === "COMPLETED") {
        return "complete";
    }
    if (status === "NO_SHOW" || status === "CANCELLED") {
        return "attention";
    }
    return "neutral";
}

interface DoctorAppointmentsViewProps {
    sessionIdInput: string;
    selectedSessionId: number | null;
    sessionIdError: string;
    onSessionIdChange: (value: string) => void;
    onSelectSession: () => void;
    queue: PageResponse<DoctorQueueItem> | null;
    loading: boolean;
    error: string;
    page: number;
    updatingAppointmentId: number | null;
    successMessage: string;
    onRetry: () => void;
    onPrevious: () => void;
    onNext: () => void;
    onUpdateStatus: (appointmentId: number, status: AppointmentStatus) => void;
}

export function DoctorAppointmentsView({
    sessionIdInput,
    selectedSessionId,
    sessionIdError,
    onSessionIdChange,
    onSelectSession,
    queue,
    loading,
    error,
    page,
    updatingAppointmentId,
    successMessage,
    onRetry,
    onPrevious,
    onNext,
    onUpdateStatus,
}: DoctorAppointmentsViewProps) {
    return (
        <>
            <PageHeader
                title="Appointments"
                description="Review a session queue and update appointment progress."
            />

            <section className="content-panel booking-panel" aria-labelledby="doctor-queue-heading">
                <div className="booking-section-heading">
                    <h3 id="doctor-queue-heading">Appointment queue</h3>
                    <p>
                        The backend does not yet provide a doctor-session list. Enter a session ID
                        from your schedule; the server verifies that the session belongs to your account.
                    </p>
                </div>

                <form
                    className="doctor-session-form"
                    onSubmit={(event) => {
                        event.preventDefault();
                        onSelectSession();
                    }}
                >
                    <label className="booking-field" htmlFor="doctor-session-id">
                        <span>Session ID</span>
                        <input
                            id="doctor-session-id"
                            type="number"
                            min="1"
                            step="1"
                            inputMode="numeric"
                            value={sessionIdInput}
                            aria-invalid={Boolean(sessionIdError)}
                            aria-describedby={sessionIdError ? "doctor-session-id-error" : undefined}
                            onChange={(event) => onSessionIdChange(event.target.value)}
                        />
                    </label>
                    <button className="booking-button booking-button-primary" type="submit">
                        Load queue
                    </button>
                    {sessionIdError && (
                        <p id="doctor-session-id-error" className="booking-field-error" role="alert">
                            {sessionIdError}
                        </p>
                    )}
                </form>

                {successMessage && (
                    <p className="booking-notice booking-notice-success" role="status">
                        {successMessage}
                    </p>
                )}
                {selectedSessionId !== null && (
                    <div className="doctor-queue-heading">
                        <h4>Session {selectedSessionId}</h4>
                        <button
                            className="booking-button"
                            type="button"
                            disabled={loading}
                            onClick={onRetry}
                        >
                            Refresh queue
                        </button>
                    </div>
                )}
                {loading && <p role="status">Loading appointment queue...</p>}
                {error && (
                    <div className="booking-notice booking-notice-error" role="alert">
                        <p>{error}</p>
                        <button type="button" onClick={onRetry}>Retry</button>
                    </div>
                )}
                {!loading && !error && queue?.content.length === 0 && (
                    <p className="booking-empty">No appointments are currently listed for this session.</p>
                )}
                {queue && queue.content.length > 0 && (
                    <div className="booking-list">
                        {queue.content.map((appointment) => {
                            const actions = allowedDoctorStatusActions(appointment);
                            return (
                                <article className="booking-card" key={appointment.appointmentId}>
                                    <div className="booking-card-heading">
                                        <div>
                                            <h4>Appointment #{appointment.appointmentNumber}</h4>
                                            <p>Patient ID: {appointment.patientId}</p>
                                        </div>
                                        <span className={`booking-status queue-status-${statusTone(appointment.status)}`}>
                                            {statusLabel(appointment.status)}
                                        </span>
                                    </div>
                                    <dl className="booking-details">
                                        <div><dt>Session type</dt><dd>{appointment.sessionType}</dd></div>
                                        <div><dt>Session ID</dt><dd>{appointment.sessionId}</dd></div>
                                    </dl>
                                    {actions.length > 0 && (
                                        <div className="booking-actions">
                                            {actions.map((status) => (
                                                <button
                                                    key={status}
                                                    type="button"
                                                    className={status === "NO_SHOW"
                                                        ? "booking-button booking-button-danger"
                                                        : "booking-button booking-button-primary"}
                                                    disabled={updatingAppointmentId !== null}
                                                    onClick={() => onUpdateStatus(appointment.appointmentId, status)}
                                                >
                                                    {updatingAppointmentId === appointment.appointmentId
                                                        ? "Updating..."
                                                        : `Mark ${statusLabel(status)}`}
                                                </button>
                                            ))}
                                        </div>
                                    )}
                                </article>
                            );
                        })}
                    </div>
                )}
                {queue && queue.totalPages > 1 && (
                    <nav className="booking-pagination" aria-label="Appointment queue pages">
                        <button type="button" onClick={onPrevious} disabled={page === 0}>
                            Previous
                        </button>
                        <span>Page {page + 1} of {queue.totalPages}</span>
                        <button
                            type="button"
                            onClick={onNext}
                            disabled={page + 1 >= queue.totalPages}
                        >
                            Next
                        </button>
                    </nav>
                )}
            </section>
        </>
    );
}

export default function DoctorAppointments() {
    const router = useRouter();
    const [sessionIdInput, setSessionIdInput] = useState("");
    const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
    const [sessionIdError, setSessionIdError] = useState("");
    const [page, setPage] = useState(0);
    const [revision, setRevision] = useState(0);
    const [queue, setQueue] = useState<PageResponse<DoctorQueueItem> | null>(null);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [updatingAppointmentId, setUpdatingAppointmentId] = useState<number | null>(null);
    const [successMessage, setSuccessMessage] = useState("");

    useEffect(() => {
        if (selectedSessionId === null) {
            return;
        }
        let current = true;
        fetchDoctorQueue(selectedSessionId, page).then((result) => {
            if (current) {
                setQueue(result);
            }
        }).catch((requestError: unknown) => {
            if (!current) {
                return;
            }
            const outcome = safeQueueError(requestError);
            setError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        }).finally(() => {
            if (current) {
                setLoading(false);
            }
        });
        return () => {
            current = false;
        };
    }, [page, revision, router, selectedSessionId]);

    function selectSession() {
        const sessionId = Number(sessionIdInput);
        if (!/^[1-9]\d*$/.test(sessionIdInput) || !Number.isSafeInteger(sessionId)) {
            setSessionIdError("Enter a positive whole-number session ID.");
            return;
        }
        setSessionIdError("");
        setError("");
        setSuccessMessage("");
        setQueue(null);
        setLoading(true);
        setPage(0);
        setSelectedSessionId(sessionId);
        setRevision((current) => current + 1);
    }

    async function updateStatus(appointmentId: number, status: AppointmentStatus) {
        setUpdatingAppointmentId(appointmentId);
        setError("");
        setSuccessMessage("");
        try {
            await updateDoctorAppointmentStatus(appointmentId, status);
            setSuccessMessage(`Appointment #${appointmentId} updated to ${statusLabel(status)}.`);
            setQueue(null);
            setLoading(true);
            setError("");
            setRevision((current) => current + 1);
        } catch (requestError) {
            const outcome = safeQueueError(requestError);
            setError(outcome.message);
            if (outcome.unauthorized) {
                router.replace("/login");
            }
        } finally {
            setUpdatingAppointmentId(null);
        }
    }

    return (
        <DoctorAppointmentsView
            sessionIdInput={sessionIdInput}
            selectedSessionId={selectedSessionId}
            sessionIdError={sessionIdError}
            onSessionIdChange={(value) => {
                setSessionIdInput(value);
                setSessionIdError("");
            }}
            onSelectSession={selectSession}
            queue={queue}
            loading={loading}
            error={error}
            page={page}
            updatingAppointmentId={updatingAppointmentId}
            successMessage={successMessage}
            onRetry={() => {
                setQueue(null);
                setLoading(true);
                setError("");
                setRevision((current) => current + 1);
            }}
            onPrevious={() => {
                setQueue(null);
                setLoading(true);
                setError("");
                setPage((current) => Math.max(0, current - 1));
            }}
            onNext={() => {
                if (queue && page + 1 < queue.totalPages) {
                    setQueue(null);
                    setLoading(true);
                    setError("");
                    setPage((current) => current + 1);
                }
            }}
            onUpdateStatus={(appointmentId, status) => void updateStatus(appointmentId, status)}
        />
    );
}
