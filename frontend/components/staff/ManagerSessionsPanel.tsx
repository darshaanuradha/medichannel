"use client";

import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    cancelSession,
    createSession,
    delaySession,
    extractManagerApiError,
    listDoctors,
    listRooms,
    listSessions,
    updateSession,
    type CreateManagerSessionRequest,
    type ManagerDoctor,
    type ManagerRoom,
    type ManagerSession,
    type ManagerSessionStatus,
    type ManagerSessionType,
    type PageResponse,
} from "@/lib/manager-api";
import {
    subscribeSessionAvailability,
    type SessionAvailabilityUpdatePayload,
} from "@/lib/realtime-client";

type ModeFilter = "ALL" | ManagerSessionType;
type StatusFilter = "ALL" | ManagerSessionStatus;

interface SessionFormValues {
    doctorId: string;
    sessionType: ManagerSessionType;
    roomId: string;
    sessionDate: string;
    startTime: string;
    endTime: string;
    minutesPerPatient: string;
    maxPatients: string;
    fee: string;
}

const PAGE_SIZE = 20;

function getColomboToday(): string {
    return new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Colombo",
    }).format(new Date());
}

function emptySessionForm(): SessionFormValues {
    return {
        doctorId: "",
        sessionType: "PHYSICAL",
        roomId: "",
        sessionDate: getColomboToday(),
        startTime: "09:00",
        endTime: "12:00",
        minutesPerPatient: "15",
        maxPatients: "20",
        fee: "",
    };
}

function formatTimeShort(value: string): string {
    return value.length >= 5 ? value.slice(0, 5) : value;
}

function formatFee(fee: number): string {
    return `LKR ${fee.toLocaleString("en-LK", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })}`;
}

function statusBadgeClass(status: ManagerSessionStatus): string {
    switch (status) {
        case "CANCELLED":
            return "!bg-rose-50 !text-rose-700";
        case "COMPLETED":
            return "!bg-slate-100 !text-slate-700";
        case "IN_PROGRESS":
            return "!bg-emerald-50 !text-emerald-700";
        default:
            return "";
    }
}

export default function ManagerSessionsPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [dateFilter, setDateFilter] = useState("");
    const [doctorFilter, setDoctorFilter] = useState("");
    const [roomFilter, setRoomFilter] = useState("");
    const [modeFilter, setModeFilter] = useState<ModeFilter>("ALL");
    const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
    const [refreshKey, setRefreshKey] = useState(0);

    const [sessionsPage, setSessionsPage] = useState<PageResponse<ManagerSession> | null>(null);
    const [doctors, setDoctors] = useState<ManagerDoctor[]>([]);
    const [rooms, setRooms] = useState<ManagerRoom[]>([]);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");
    const [bannerMessage, setBannerMessage] = useState("");

    const [formModalOpen, setFormModalOpen] = useState(false);
    const [editingSession, setEditingSession] = useState<ManagerSession | null>(null);
    const [formValues, setFormValues] = useState<SessionFormValues>(emptySessionForm);
    const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
    const [formError, setFormError] = useState("");
    const [formSubmitting, setFormSubmitting] = useState(false);

    const [delayTarget, setDelayTarget] = useState<ManagerSession | null>(null);
    const [delayMinutes, setDelayMinutes] = useState("15");
    const [delayReason, setDelayReason] = useState("");
    const [delayErrors, setDelayErrors] = useState<Record<string, string>>({});
    const [delayError, setDelayError] = useState("");
    const [delaySubmitting, setDelaySubmitting] = useState(false);

    const [cancelTarget, setCancelTarget] = useState<ManagerSession | null>(null);
    const [cancelledReason, setCancelledReason] = useState("");
    const [cancelError, setCancelError] = useState("");
    const [cancelSubmitting, setCancelSubmitting] = useState(false);

    const refreshSessions = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;
        void Promise.all([
            listDoctors({ page: 0, size: 100 }),
            listRooms({ page: 0, size: 100 }),
        ])
            .then(([doctorsResponse, roomsResponse]) => {
                if (activeRequest) {
                    setDoctors(doctorsResponse.content);
                    setRooms(roomsResponse.content);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(error);
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [router]);

    useEffect(() => {
        let activeRequest = true;

        void listSessions({
            page,
            size: PAGE_SIZE,
            date: dateFilter || undefined,
            doctorId: doctorFilter ? Number(doctorFilter) : undefined,
            roomId: roomFilter ? Number(roomFilter) : undefined,
            status: statusFilter === "ALL" ? undefined : statusFilter,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setSessionsPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Clinic sessions could not be loaded. Please try again.",
                );
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                    return;
                }
                setListError(info.message);
            })
            .finally(() => {
                if (activeRequest) {
                    setLoading(false);
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [dateFilter, doctorFilter, page, refreshKey, roomFilter, router, statusFilter]);

    function openCreateModal() {
        setEditingSession(null);
        setFormValues(emptySessionForm());
        setFieldErrors({});
        setFormError("");
        setFormModalOpen(true);
    }

    function openEditModal(session: ManagerSession) {
        setEditingSession(session);
        setFormValues({
            doctorId: String(session.doctorId),
            sessionType: session.sessionType,
            roomId: session.roomId !== null ? String(session.roomId) : "",
            sessionDate: session.sessionDate,
            startTime: formatTimeShort(session.startTime),
            endTime: formatTimeShort(session.endTime),
            minutesPerPatient: String(session.minutesPerPatient),
            maxPatients: String(session.maxPatients),
            fee: session.fee.toFixed(2),
        });
        setFieldErrors({});
        setFormError("");
        setFormModalOpen(true);
    }

    function closeFormModal() {
        if (formSubmitting) {
            return;
        }
        setFormModalOpen(false);
        setEditingSession(null);
        setFieldErrors({});
        setFormError("");
    }

    function handleDoctorSelect(doctorIdValue: string) {
        const selected = doctors.find((doctor) => String(doctor.id) === doctorIdValue);
        setFormValues((current) => ({
            ...current,
            doctorId: doctorIdValue,
            fee:
                editingSession === null && selected
                    ? selected.consultationFee.toFixed(2)
                    : current.fee,
        }));
        setFieldErrors((current) => ({ ...current, doctorId: "", fee: "" }));
    }

    function handleSessionTypeChange(mode: ManagerSessionType) {
        setFormValues((current) => ({
            ...current,
            sessionType: mode,
            roomId: mode === "ONLINE" ? "" : current.roomId,
        }));
        setFieldErrors((current) => ({ ...current, sessionType: "", roomId: "" }));
    }

    function validateSessionForm(values: SessionFormValues): Record<string, string> {
        const errors: Record<string, string> = {};
        if (!values.doctorId || Number(values.doctorId) <= 0) {
            errors.doctorId = "Select a doctor.";
        }
        if (values.sessionType === "PHYSICAL" && (!values.roomId || Number(values.roomId) <= 0)) {
            errors.roomId = "Physical sessions require an active room.";
        }
        if (!values.sessionDate) {
            errors.sessionDate = "Session date is required.";
        } else if (editingSession === null && values.sessionDate < getColomboToday()) {
            errors.sessionDate = "Session date cannot be in the past.";
        }
        if (!values.startTime) {
            errors.startTime = "Start time is required.";
        }
        if (!values.endTime) {
            errors.endTime = "End time is required.";
        } else if (values.startTime && values.endTime <= values.startTime) {
            errors.endTime = "End time must be after start time.";
        }

        const slotMinutes = Number(values.minutesPerPatient);
        if (!Number.isInteger(slotMinutes) || slotMinutes < 5 || slotMinutes > 30) {
            errors.minutesPerPatient = "Minutes per patient must be between 5 and 30.";
        }

        const maxPatients = Number(values.maxPatients);
        if (!Number.isInteger(maxPatients) || maxPatients < 1 || maxPatients > 60) {
            errors.maxPatients = "Maximum patients must be between 1 and 60.";
        }

        const feeText = values.fee.trim();
        if (!feeText || !/^\d{1,10}(\.\d{1,2})?$/.test(feeText) || Number(feeText) < 0) {
            errors.fee = "Enter a valid non-negative fee (e.g. 3500.00).";
        }
        return errors;
    }

    async function handleSessionSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (formSubmitting) {
            return;
        }

        setFormError("");
        const validationErrors = validateSessionForm(formValues);
        setFieldErrors(validationErrors);
        if (Object.keys(validationErrors).length > 0) {
            return;
        }

        const payload: CreateManagerSessionRequest = {
            doctorId: Number(formValues.doctorId),
            roomId:
                formValues.sessionType === "PHYSICAL"
                    ? Number(formValues.roomId)
                    : null,
            sessionDate: formValues.sessionDate,
            startTime: formValues.startTime,
            endTime: formValues.endTime,
            sessionType: formValues.sessionType,
            minutesPerPatient: Number(formValues.minutesPerPatient),
            maxPatients: Number(formValues.maxPatients),
            fee: Number(formValues.fee.trim()),
        };

        setFormSubmitting(true);
        try {
            if (editingSession) {
                const updated = await updateSession(editingSession.id, payload);
                setBannerMessage(
                    `Session #${updated.id} for ${updated.doctorName} on ${updated.sessionDate} was updated.`,
                );
            } else {
                const created = await createSession(payload);
                setBannerMessage(
                    `Session #${created.id} for ${created.doctorName} on ${created.sessionDate} was scheduled.`,
                );
            }
            setFormModalOpen(false);
            setEditingSession(null);
            setFieldErrors({});
            refreshSessions();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to save the clinic session. Please check for overlaps and try again.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setFormError(info.message);
            if (Object.keys(info.fieldErrors).length > 0) {
                setFieldErrors(info.fieldErrors);
            }
        } finally {
            setFormSubmitting(false);
        }
    }

    function openDelayModal(session: ManagerSession) {
        setDelayTarget(session);
        setDelayMinutes(String(Math.max(session.delayMinutes, 15)));
        setDelayReason("");
        setDelayErrors({});
        setDelayError("");
    }

    async function handleDelaySubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (!delayTarget || delaySubmitting) {
            return;
        }

        const minutes = Number(delayMinutes);
        if (!Number.isInteger(minutes) || minutes < 1) {
            setDelayErrors({ delayMinutes: "Delay must be at least 1 minute." });
            return;
        }

        setDelaySubmitting(true);
        setDelayError("");
        setDelayErrors({});
        try {
            const updated = await delaySession(delayTarget.id, {
                delayMinutes: minutes,
                delayReason: delayReason.trim() || null,
            });
            setBannerMessage(
                `Session #${updated.id} delay updated to +${updated.delayMinutes} minutes (BR-06 slots shifted).`,
            );
            setDelayTarget(null);
            refreshSessions();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to record the session delay.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setDelayError(info.message);
            if (Object.keys(info.fieldErrors).length > 0) {
                setDelayErrors(info.fieldErrors);
            }
        } finally {
            setDelaySubmitting(false);
        }
    }

    function openCancelModal(session: ManagerSession) {
        setCancelTarget(session);
        setCancelledReason("");
        setCancelError("");
    }

    async function handleCancelSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (!cancelTarget || cancelSubmitting) {
            return;
        }

        setCancelSubmitting(true);
        setCancelError("");
        try {
            const cancelled = await cancelSession(cancelTarget.id, {
                cancelledReason: cancelledReason.trim() || null,
            });
            setBannerMessage(
                `Session #${cancelled.id} was cancelled and active appointments were updated.`,
            );
            setCancelTarget(null);
            refreshSessions();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to cancel this clinic session.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setCancelError(info.message);
        } finally {
            setCancelSubmitting(false);
        }
    }

    const selectableDoctors = doctors.filter(
        (doctor) => doctor.active || (editingSession !== null && doctor.id === editingSession.doctorId),
    );
    const selectableRooms = rooms.filter(
        (room) => room.active || (editingSession !== null && room.id === editingSession.roomId),
    );
    const visibleSessions = useMemo(
        () =>
            sessionsPage
                ? sessionsPage.content.filter(
                      (session) => modeFilter === "ALL" || session.sessionType === modeFilter,
                  )
                : [],
        [modeFilter, sessionsPage],
    );

    const activeAvailabilitySessionIdsKey = useMemo(
        () =>
            visibleSessions
                .filter(
                    (session) =>
                        session.status !== "CANCELLED" && session.status !== "COMPLETED",
                )
                .map((session) => session.id)
                .sort((left, right) => left - right)
                .join(","),
        [visibleSessions],
    );

    useEffect(() => {
        if (!activeAvailabilitySessionIdsKey) {
            return;
        }
        const sessionIds = activeAvailabilitySessionIdsKey
            .split(",")
            .map((value) => Number(value))
            .filter((value) => Number.isInteger(value) && value > 0);

        const cleanups = sessionIds.map((sessionId) =>
            subscribeSessionAvailability(
                sessionId,
                (payload: SessionAvailabilityUpdatePayload) => {
                    setSessionsPage((current) => {
                        if (!current) {
                            return current;
                        }
                        let changed = false;
                        const nextContent = current.content.map((row) => {
                            if (row.id !== payload.sessionId) {
                                return row;
                            }
                            changed = true;
                            return {
                                ...row,
                                bookedCount: payload.bookedCount,
                                maxPatients: payload.maxPatients,
                                remainingSlots: payload.remainingSlots,
                                status: payload.sessionStatus as ManagerSessionStatus,
                            };
                        });
                        return changed ? { ...current, content: nextContent } : current;
                    });
                },
            ),
        );

        return () => {
            for (const cleanup of cleanups) {
                cleanup();
            }
        };
    }, [activeAvailabilitySessionIdsKey]);
    const totalPages = sessionsPage ? Math.max(sessionsPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = sessionsPage !== null && page + 1 < sessionsPage.totalPages;

    return (
        <>
            <PageHeader
                title="Clinic Sessions"
                description="Schedule consultation sessions, prevent doctor/room overlaps, record delays, or cancel sessions."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-sessions-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-sessions-heading">Session schedule</h3>
                        <p className="text-sm text-slate-500">
                            Filter by date, doctor, room, mode, or session status.
                        </p>
                    </div>
                    <button
                        type="button"
                        className="primary-button"
                        onClick={openCreateModal}
                    >
                        Schedule session
                    </button>
                </div>

                <div className="grid gap-3 md:grid-cols-5">
                    <div className="staff-create-field">
                        <label htmlFor="sessions-date-filter">Date</label>
                        <div className="flex gap-2">
                            <input
                                id="sessions-date-filter"
                                type="date"
                                value={dateFilter}
                                onChange={(event) => {
                                    setDateFilter(event.target.value);
                                    setPage(0);
                                }}
                            />
                            <button
                                type="button"
                                className="booking-button shrink-0"
                                onClick={() => {
                                    setDateFilter(dateFilter === getColomboToday() ? "" : getColomboToday());
                                    setPage(0);
                                }}
                            >
                                {dateFilter === getColomboToday() ? "All" : "Today"}
                            </button>
                        </div>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="sessions-doctor-filter">Doctor</label>
                        <select
                            id="sessions-doctor-filter"
                            value={doctorFilter}
                            onChange={(event) => {
                                setDoctorFilter(event.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All doctors</option>
                            {doctors.map((doctor) => (
                                <option key={doctor.id} value={String(doctor.id)}>
                                    {doctor.displayName}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="sessions-room-filter">Room</label>
                        <select
                            id="sessions-room-filter"
                            value={roomFilter}
                            onChange={(event) => {
                                setRoomFilter(event.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All rooms</option>
                            {rooms.map((room) => (
                                <option key={room.id} value={String(room.id)}>
                                    {room.roomNumber}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="sessions-mode-filter">Mode</label>
                        <select
                            id="sessions-mode-filter"
                            value={modeFilter}
                            onChange={(event) => setModeFilter(event.target.value as ModeFilter)}
                        >
                            <option value="ALL">All modes</option>
                            <option value="PHYSICAL">Physical</option>
                            <option value="ONLINE">Online</option>
                        </select>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="sessions-status-filter">Status</label>
                        <select
                            id="sessions-status-filter"
                            value={statusFilter}
                            onChange={(event) => {
                                setStatusFilter(event.target.value as StatusFilter);
                                setPage(0);
                            }}
                        >
                            <option value="ALL">All statuses</option>
                            <option value="SCHEDULED">Scheduled</option>
                            <option value="OPEN">Open</option>
                            <option value="IN_PROGRESS">In progress</option>
                            <option value="COMPLETED">Completed</option>
                            <option value="CANCELLED">Cancelled</option>
                        </select>
                    </div>
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshSessions}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading clinic sessions...
                    </p>
                )}

                {!loading && !listError && visibleSessions.length === 0 && (
                    <p className="booking-empty">
                        No clinic sessions match the current filters.
                    </p>
                )}

                {!loading && sessionsPage && visibleSessions.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Clinic sessions schedule
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Doctor</th>
                                        <th scope="col">Date & Time</th>
                                        <th scope="col">Mode / Room</th>
                                        <th scope="col">Capacity</th>
                                        <th scope="col">Fee</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {visibleSessions.map((session) => {
                                        const canEditOrCancel =
                                            session.status !== "CANCELLED" && session.status !== "COMPLETED";
                                        const canDelay =
                                            session.status === "OPEN"
                                            || session.status === "SCHEDULED"
                                            || session.status === "IN_PROGRESS";

                                        return (
                                            <tr key={session.id}>
                                                <td data-label="Doctor">
                                                    <div className="font-semibold text-slate-900">
                                                        {session.doctorName}
                                                    </div>
                                                    <div className="text-xs text-slate-500">
                                                        {session.specialisationName}
                                                    </div>
                                                </td>
                                                <td data-label="Date & Time">
                                                    <div>{session.sessionDate}</div>
                                                    <div className="text-xs text-slate-500">
                                                        {formatTimeShort(session.startTime)} –{" "}
                                                        {formatTimeShort(session.endTime)} ({session.minutesPerPatient} min/slot)
                                                    </div>
                                                </td>
                                                <td data-label="Mode / Room">
                                                    <div>{session.sessionType}</div>
                                                    <div className="text-xs text-slate-500">
                                                        {session.sessionType === "ONLINE"
                                                            ? "Online"
                                                            : session.roomNumber ?? "—"}
                                                    </div>
                                                </td>
                                                <td data-label="Capacity">
                                                    <div>
                                                        {session.bookedCount} / {session.maxPatients}
                                                    </div>
                                                    <div className="text-xs text-slate-500">
                                                        {session.status === "CANCELLED" || session.status === "COMPLETED"
                                                            ? "0 slots open"
                                                            : `${
                                                                  session.remainingSlots
                                                                  ?? Math.max(
                                                                      session.maxPatients - session.bookedCount,
                                                                      0,
                                                                  )
                                                              } slots remaining`}
                                                    </div>
                                                </td>
                                                <td data-label="Fee">{formatFee(session.fee)}</td>
                                                <td data-label="Status">
                                                    <div className="flex flex-wrap gap-1">
                                                        <span className={`booking-status ${statusBadgeClass(session.status)}`}>
                                                            {session.status}
                                                        </span>
                                                        {session.delayMinutes > 0 && (
                                                            <span className="booking-status !bg-amber-50 !text-amber-700">
                                                                +{session.delayMinutes}m delay
                                                            </span>
                                                        )}
                                                    </div>
                                                </td>
                                                <td data-label="Actions">
                                                    <div className="booking-actions">
                                                        <button
                                                            type="button"
                                                            className="booking-button"
                                                            disabled={!canEditOrCancel}
                                                            onClick={() => openEditModal(session)}
                                                        >
                                                            Edit
                                                        </button>
                                                        <button
                                                            type="button"
                                                            className="booking-button"
                                                            disabled={!canDelay}
                                                            onClick={() => openDelayModal(session)}
                                                        >
                                                            Delay
                                                        </button>
                                                        <button
                                                            type="button"
                                                            className="booking-button booking-button-danger"
                                                            disabled={!canEditOrCancel}
                                                            onClick={() => openCancelModal(session)}
                                                        >
                                                            Cancel
                                                        </button>
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>

                        <div className="staff-pagination">
                            <p aria-live="polite">
                                {sessionsPage.totalElements} session{sessionsPage.totalElements === 1 ? "" : "s"}
                            </p>
                            <div className="staff-pagination-controls">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    disabled={!hasPreviousPage || loading}
                                    onClick={() => setPage((current) => Math.max(current - 1, 0))}
                                >
                                    Previous
                                </button>
                                <span>
                                    Page {sessionsPage.page + 1} of {totalPages}
                                </span>
                                <button
                                    type="button"
                                    className="secondary-button"
                                    disabled={!hasNextPage || loading}
                                    onClick={() => setPage((current) => current + 1)}
                                >
                                    Next
                                </button>
                            </div>
                        </div>
                    </>
                )}
            </section>

            {formModalOpen && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="session-modal-title"
                >
                    <div className="w-full max-w-xl rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <div className="mb-4 flex items-start justify-between gap-4">
                            <div>
                                <h3 id="session-modal-title" className="text-lg font-semibold text-slate-900">
                                    {editingSession
                                        ? `Edit Session #${editingSession.id}`
                                        : "Schedule Clinic Session"}
                                </h3>
                                <p className="mt-1 text-sm text-slate-500">
                                    Overlapping doctor or physical room time windows are blocked automatically (BR-02).
                                </p>
                            </div>
                            <button
                                type="button"
                                className="booking-button"
                                onClick={closeFormModal}
                                disabled={formSubmitting}
                            >
                                Close
                            </button>
                        </div>

                        {formError && (
                            <p className="staff-create-alert staff-create-alert-error mb-4" role="alert">
                                {formError}
                            </p>
                        )}

                        <form className="grid gap-4" onSubmit={handleSessionSubmit} noValidate>
                            <div className="grid gap-4 sm:grid-cols-2">
                                <div className="staff-create-field">
                                    <label htmlFor="session-doctor-select">Doctor</label>
                                    <select
                                        id="session-doctor-select"
                                        value={formValues.doctorId}
                                        onChange={(event) => handleDoctorSelect(event.target.value)}
                                        aria-invalid={Boolean(fieldErrors.doctorId)}
                                        disabled={formSubmitting}
                                    >
                                        <option value="">Select doctor</option>
                                        {selectableDoctors.map((doctor) => (
                                            <option key={doctor.id} value={String(doctor.id)}>
                                                {doctor.displayName} ({doctor.specialisationName})
                                            </option>
                                        ))}
                                    </select>
                                    {fieldErrors.doctorId && (
                                        <p className="staff-create-field-error">{fieldErrors.doctorId}</p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="session-type-select">Session mode</label>
                                    <select
                                        id="session-type-select"
                                        value={formValues.sessionType}
                                        onChange={(event) =>
                                            handleSessionTypeChange(event.target.value as ManagerSessionType)
                                        }
                                        aria-invalid={Boolean(fieldErrors.sessionType)}
                                        disabled={formSubmitting}
                                    >
                                        <option value="PHYSICAL">PHYSICAL</option>
                                        <option value="ONLINE">ONLINE</option>
                                    </select>
                                    {fieldErrors.sessionType && (
                                        <p className="staff-create-field-error">{fieldErrors.sessionType}</p>
                                    )}
                                </div>
                            </div>

                            <div className="grid gap-4 sm:grid-cols-2">
                                <div className="staff-create-field">
                                    <label htmlFor="session-room-select">
                                        {formValues.sessionType === "ONLINE"
                                            ? "Room (not required for Online)"
                                            : "Room"}
                                    </label>
                                    <select
                                        id="session-room-select"
                                        value={formValues.roomId}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                roomId: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, roomId: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.roomId)}
                                        disabled={formSubmitting || formValues.sessionType === "ONLINE"}
                                    >
                                        <option value="">
                                            {formValues.sessionType === "ONLINE"
                                                ? "No room needed (Online)"
                                                : "Select consultation room"}
                                        </option>
                                        {selectableRooms.map((room) => (
                                            <option key={room.id} value={String(room.id)}>
                                                {room.roomNumber}
                                                {room.location ? ` · ${room.location}` : ""}
                                            </option>
                                        ))}
                                    </select>
                                    {fieldErrors.roomId && (
                                        <p className="staff-create-field-error">{fieldErrors.roomId}</p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="session-date-input">Session date</label>
                                    <input
                                        id="session-date-input"
                                        type="date"
                                        value={formValues.sessionDate}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                sessionDate: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, sessionDate: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.sessionDate)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.sessionDate && (
                                        <p className="staff-create-field-error">{fieldErrors.sessionDate}</p>
                                    )}
                                </div>
                            </div>

                            <div className="grid gap-4 sm:grid-cols-2">
                                <div className="staff-create-field">
                                    <label htmlFor="session-start-input">Start time</label>
                                    <input
                                        id="session-start-input"
                                        type="time"
                                        value={formValues.startTime}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                startTime: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, startTime: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.startTime)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.startTime && (
                                        <p className="staff-create-field-error">{fieldErrors.startTime}</p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="session-end-input">End time</label>
                                    <input
                                        id="session-end-input"
                                        type="time"
                                        value={formValues.endTime}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                endTime: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, endTime: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.endTime)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.endTime && (
                                        <p className="staff-create-field-error">{fieldErrors.endTime}</p>
                                    )}
                                </div>
                            </div>

                            <div className="grid gap-4 sm:grid-cols-3">
                                <div className="staff-create-field">
                                    <label htmlFor="session-slot-input">Minutes / patient</label>
                                    <input
                                        id="session-slot-input"
                                        type="number"
                                        min={5}
                                        max={30}
                                        value={formValues.minutesPerPatient}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                minutesPerPatient: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({
                                                ...current,
                                                minutesPerPatient: "",
                                            }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.minutesPerPatient)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.minutesPerPatient && (
                                        <p className="staff-create-field-error">{fieldErrors.minutesPerPatient}</p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="session-capacity-input">Max patients</label>
                                    <input
                                        id="session-capacity-input"
                                        type="number"
                                        min={1}
                                        max={60}
                                        value={formValues.maxPatients}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                maxPatients: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, maxPatients: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.maxPatients)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.maxPatients && (
                                        <p className="staff-create-field-error">{fieldErrors.maxPatients}</p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="session-fee-input">Fee (LKR)</label>
                                    <input
                                        id="session-fee-input"
                                        type="number"
                                        min="0"
                                        step="0.01"
                                        value={formValues.fee}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                fee: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, fee: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.fee)}
                                        disabled={formSubmitting}
                                    />
                                    {fieldErrors.fee && (
                                        <p className="staff-create-field-error">{fieldErrors.fee}</p>
                                    )}
                                </div>
                            </div>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={closeFormModal}
                                    disabled={formSubmitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={formSubmitting}
                                >
                                    {formSubmitting
                                        ? "Saving..."
                                        : editingSession
                                          ? "Save changes"
                                          : "Schedule session"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {delayTarget && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="delay-modal-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="delay-modal-title" className="text-lg font-semibold text-slate-900">
                            Record Session Delay (#{delayTarget.id})
                        </h3>
                        <p className="mt-1 text-sm text-slate-500">
                            {delayTarget.doctorName} · {delayTarget.sessionDate} ({formatTimeShort(delayTarget.startTime)})
                        </p>

                        {delayError && (
                            <p className="staff-create-alert staff-create-alert-error mt-4" role="alert">
                                {delayError}
                            </p>
                        )}

                        <form className="mt-4 grid gap-4" onSubmit={handleDelaySubmit} noValidate>
                            <div className="staff-create-field">
                                <label htmlFor="delay-minutes-input">Delay minutes</label>
                                <input
                                    id="delay-minutes-input"
                                    type="number"
                                    min={1}
                                    value={delayMinutes}
                                    onChange={(event) => {
                                        setDelayMinutes(event.target.value);
                                        setDelayErrors({});
                                    }}
                                    aria-invalid={Boolean(delayErrors.delayMinutes)}
                                    disabled={delaySubmitting}
                                />
                                {delayErrors.delayMinutes && (
                                    <p className="staff-create-field-error">{delayErrors.delayMinutes}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="delay-reason-input">Reason (optional)</label>
                                <input
                                    id="delay-reason-input"
                                    type="text"
                                    maxLength={500}
                                    placeholder="e.g. Doctor delayed in ward round"
                                    value={delayReason}
                                    onChange={(event) => setDelayReason(event.target.value)}
                                    disabled={delaySubmitting}
                                />
                            </div>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={() => !delaySubmitting && setDelayTarget(null)}
                                    disabled={delaySubmitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={delaySubmitting}
                                >
                                    {delaySubmitting ? "Saving..." : "Apply delay"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {cancelTarget && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="cancel-modal-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="cancel-modal-title" className="text-lg font-semibold text-slate-900">
                            Cancel Session #{cancelTarget.id}?
                        </h3>
                        <p className="mt-2 text-sm text-slate-600">
                            Cancelling {cancelTarget.doctorName}&apos;s session on {cancelTarget.sessionDate} will
                            also cancel all <strong>{cancelTarget.bookedCount}</strong> active appointments in this session.
                        </p>

                        {cancelError && (
                            <p className="staff-create-alert staff-create-alert-error mt-4" role="alert">
                                {cancelError}
                            </p>
                        )}

                        <form className="mt-4 grid gap-4" onSubmit={handleCancelSubmit} noValidate>
                            <div className="staff-create-field">
                                <label htmlFor="cancel-reason-input">Cancellation reason (optional)</label>
                                <input
                                    id="cancel-reason-input"
                                    type="text"
                                    maxLength={500}
                                    placeholder="e.g. Doctor unavailable due to emergency"
                                    value={cancelledReason}
                                    onChange={(event) => setCancelledReason(event.target.value)}
                                    disabled={cancelSubmitting}
                                />
                            </div>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={() => !cancelSubmitting && setCancelTarget(null)}
                                    disabled={cancelSubmitting}
                                >
                                    Keep session
                                </button>
                                <button
                                    type="submit"
                                    className="booking-button booking-button-danger"
                                    disabled={cancelSubmitting}
                                >
                                    {cancelSubmitting ? "Cancelling..." : "Confirm cancellation"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </>
    );
}
