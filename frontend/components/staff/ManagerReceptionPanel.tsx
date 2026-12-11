"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    createWalkInAppointment,
    extractManagerApiError,
    initialNowServingBySessionId,
    listReceptionAppointments,
    listSessions,
    markAppointmentArrived,
    recordAppointmentPayment,
    searchReceptionPatients,
    type ManagerAppointmentStatus,
    type ManagerPatientSearchHit,
    type ManagerPaymentMethod,
    type ManagerReceptionAppointment,
    type ManagerSession,
    type ManagerSessionStatus,
    type PageResponse,
} from "@/lib/manager-api";
import {
    subscribeSessionQueue,
    type SessionQueueUpdatePayload,
} from "@/lib/realtime-client";
import { formatRoomLabel } from "@/lib/public-discovery";

type StatusFilter = "ALL" | ManagerAppointmentStatus;
type PaymentFilter = "ALL" | "paid" | "unpaid";

const PAGE_SIZE = 20;

function getColomboToday(): string {
    return new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Colombo",
    }).format(new Date());
}

function formatTimeShort(value: string | null): string {
    if (!value) {
        return "—";
    }
    return value.length >= 5 ? value.slice(0, 5) : value;
}

function formatEstimatedColomboTime(isoString: string | null): string {
    if (!isoString) {
        return "—";
    }
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) {
        return "—";
    }
    return new Intl.DateTimeFormat("en-LK", {
        timeZone: "Asia/Colombo",
        hour: "2-digit",
        minute: "2-digit",
        hour12: false,
    }).format(date);
}

function formatLkr(amount: number | null | undefined): string {
    if (amount === null || amount === undefined) {
        return "—";
    }
    return `LKR ${amount.toLocaleString("en-LK", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })}`;
}

function appointmentStatusClass(status: ManagerAppointmentStatus): string {
    switch (status) {
        case "ARRIVED":
            return "!bg-sky-50 !text-sky-700";
        case "IN_CONSULTATION":
            return "!bg-indigo-50 !text-indigo-700";
        case "COMPLETED":
            return "!bg-emerald-50 !text-emerald-700";
        case "CANCELLED":
        case "NO_SHOW":
            return "!bg-rose-50 !text-rose-700";
        default:
            return "";
    }
}

export default function ManagerReceptionPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [dateFilter, setDateFilter] = useState(getColomboToday);
    const [sessionFilter, setSessionFilter] = useState("");
    const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
    const [paymentFilter, setPaymentFilter] = useState<PaymentFilter>("ALL");
    const [tokenInput, setTokenInput] = useState("");
    const [appliedToken, setAppliedToken] = useState<number | undefined>(undefined);
    const [patientTextFilter, setPatientTextFilter] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);

    const [appointmentsPage, setAppointmentsPage] =
        useState<PageResponse<ManagerReceptionAppointment> | null>(null);
    const [sessions, setSessions] = useState<ManagerSession[]>([]);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");
    const [bannerMessage, setBannerMessage] = useState("");
    const [arrivingId, setArrivingId] = useState<number | null>(null);
    const [nowServingBySessionId, setNowServingBySessionId] = useState<Record<number, number>>({});

    const [paymentTarget, setPaymentTarget] = useState<ManagerReceptionAppointment | null>(null);
    const [paymentAmount, setPaymentAmount] = useState("");
    const [paymentMethod, setPaymentMethod] = useState<ManagerPaymentMethod>("CASH");
    const [paymentStatusChoice, setPaymentStatusChoice] = useState<"PAID" | "PENDING">("PAID");
    const [paymentFieldErrors, setPaymentFieldErrors] = useState<Record<string, string>>({});
    const [paymentError, setPaymentError] = useState("");
    const [paymentSessionExpired, setPaymentSessionExpired] = useState(false);
    const [paymentSubmitting, setPaymentSubmitting] = useState(false);

    const [walkInOpen, setWalkInOpen] = useState(false);
    const [walkInSessionId, setWalkInSessionId] = useState("");
    const [walkInPatientUserId, setWalkInPatientUserId] = useState("");
    const [walkInSelectedPatient, setWalkInSelectedPatient] = useState<ManagerPatientSearchHit | null>(null);
    const [walkInPatientQuery, setWalkInPatientQuery] = useState("");
    const [walkInPatientResults, setWalkInPatientResults] = useState<ManagerPatientSearchHit[]>([]);
    const [walkInPatientSearching, setWalkInPatientSearching] = useState(false);
    const [walkInPatientSearchError, setWalkInPatientSearchError] = useState("");
    const [walkInReason, setWalkInReason] = useState("");
    const [walkInFieldErrors, setWalkInFieldErrors] = useState<Record<string, string>>({});
    const [walkInError, setWalkInError] = useState("");
    const [walkInSubmitting, setWalkInSubmitting] = useState(false);

    const refreshQueue = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;
        void listSessions({
            page: 0,
            size: 100,
            date: dateFilter || undefined,
        })
            .then((response) => {
                if (activeRequest) {
                    setSessions(response.content);
                    setNowServingBySessionId(initialNowServingBySessionId(response.content));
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
    }, [dateFilter, refreshKey, router]);

    useEffect(() => {
        let activeRequest = true;

        void listReceptionAppointments({
            page,
            size: PAGE_SIZE,
            date: dateFilter || undefined,
            sessionId: sessionFilter ? Number(sessionFilter) : undefined,
            status: statusFilter === "ALL" ? undefined : statusFilter,
            appointmentNumber: appliedToken,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setAppointmentsPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Reception queue could not be loaded. Please try again.",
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
    }, [appliedToken, dateFilter, page, refreshKey, router, sessionFilter, statusFilter]);

    const sessionsById = useMemo(() => {
        const map = new Map<number, ManagerSession>();
        for (const session of sessions) {
            map.set(session.id, session);
        }
        return map;
    }, [sessions]);

    const walkInSessions = useMemo(
        () =>
            sessions.filter(
                (session) => session.status !== "CANCELLED" && session.status !== "COMPLETED",
            ),
        [sessions],
    );

    const queueSubscriptionIdsKey = useMemo(() => {
        if (sessionFilter) {
            const parsed = Number(sessionFilter);
            return Number.isInteger(parsed) && parsed > 0 ? String(parsed) : "";
        }
        return walkInSessions
            .map((session) => session.id)
            .sort((left, right) => left - right)
            .join(",");
    }, [sessionFilter, walkInSessions]);

    useEffect(() => {
        if (!queueSubscriptionIdsKey) {
            return;
        }
        const sessionIds = queueSubscriptionIdsKey
            .split(",")
            .map((value) => Number(value))
            .filter((value) => Number.isInteger(value) && value > 0);

        const cleanups = sessionIds.map((sessionId) =>
            subscribeSessionQueue(sessionId, (payload: SessionQueueUpdatePayload) => {
                if (
                    payload.currentAppointmentNumber !== null
                    && payload.currentAppointmentNumber > 0
                ) {
                    setNowServingBySessionId((current) => ({
                        ...current,
                        [payload.sessionId]: payload.currentAppointmentNumber as number,
                    }));
                }

                setSessions((current) =>
                    current.map((session) =>
                        session.id === payload.sessionId
                            ? {
                                  ...session,
                                  status: payload.sessionStatus as ManagerSessionStatus,
                                  delayMinutes: payload.delayMinutes ?? session.delayMinutes,
                              }
                            : session,
                    ),
                );

                setAppointmentsPage((current) => {
                    if (!current) {
                        return current;
                    }
                    let changed = false;
                    const nextContent = current.content.map((row) => {
                        if (
                            payload.updatedAppointmentId !== null
                            && row.appointmentId === payload.updatedAppointmentId
                            && payload.updatedAppointmentStatus !== null
                        ) {
                            changed = true;
                            return {
                                ...row,
                                status: payload.updatedAppointmentStatus as ManagerAppointmentStatus,
                            };
                        }
                        if (
                            row.sessionId === payload.sessionId
                            && payload.sessionStatus === "CANCELLED"
                            && (row.status === "BOOKED"
                                || row.status === "ARRIVED"
                                || row.status === "IN_CONSULTATION")
                        ) {
                            changed = true;
                            return { ...row, status: "CANCELLED" as ManagerAppointmentStatus };
                        }
                        return row;
                    });
                    return changed ? { ...current, content: nextContent } : current;
                });
            }),
        );

        return () => {
            for (const cleanup of cleanups) {
                cleanup();
            }
        };
    }, [queueSubscriptionIdsKey]);

    async function handleMarkArrived(appointment: ManagerReceptionAppointment) {
        if (arrivingId !== null || appointment.status !== "BOOKED") {
            return;
        }
        setArrivingId(appointment.appointmentId);
        setListError("");
        setBannerMessage("");
        try {
            const updated = await markAppointmentArrived(appointment.appointmentId);
            setAppointmentsPage((current) =>
                current
                    ? {
                          ...current,
                          content: current.content.map((row) =>
                              row.appointmentId === updated.appointmentId ? updated : row,
                          ),
                      }
                    : current,
            );
            setBannerMessage(
                `Token #${updated.appointmentNumber} (${updated.patientName ?? "Patient"}) marked as ARRIVED.`,
            );
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to mark patient as arrived.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setListError(info.message);
        } finally {
            setArrivingId(null);
        }
    }

    function openPaymentModal(appointment: ManagerReceptionAppointment) {
        const rawFee = sessionsById.get(appointment.sessionId)?.fee;
        const numericFee = rawFee !== undefined && rawFee !== null ? Number(rawFee) : NaN;
        setPaymentTarget(appointment);
        setPaymentAmount(Number.isFinite(numericFee) ? numericFee.toFixed(2) : "");
        setPaymentMethod("CASH");
        setPaymentStatusChoice("PAID");
        setPaymentFieldErrors({});
        setPaymentError("");
        setPaymentSessionExpired(false);
    }

    async function handlePaymentSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (!paymentTarget || paymentSubmitting) {
            return;
        }

        const amountText = paymentAmount.trim();
        if (!amountText || !/^\d{1,10}(\.\d{1,2})?$/.test(amountText) || Number(amountText) < 0) {
            setPaymentFieldErrors({ amount: "Enter a valid LKR amount (e.g. 3500.00)." });
            return;
        }

        setPaymentSubmitting(true);
        setPaymentError("");
        setPaymentSessionExpired(false);
        setPaymentFieldErrors({});
        try {
            const updated = await recordAppointmentPayment(paymentTarget.appointmentId, {
                amount: Number(amountText),
                paymentMethod,
                paymentStatus: paymentStatusChoice,
            });
            setAppointmentsPage((current) =>
                current
                    ? {
                          ...current,
                          content: current.content.map((row) =>
                              row.appointmentId === updated.appointmentId ? updated : row,
                          ),
                      }
                    : current,
            );
            setBannerMessage(
                `Payment (${updated.paymentStatus.toUpperCase()} · ${updated.paymentMethod} ${formatLkr(updated.amount)}) recorded for Token #${updated.appointmentNumber}.`,
            );
            setPaymentTarget(null);
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to record payment for this appointment.",
            );
            if (info.unauthorized) {
                setPaymentSessionExpired(true);
                setPaymentError("Your manager session has expired. Please sign in again to record this payment.");
                return;
            }
            setPaymentError(info.message);
            if (Object.keys(info.fieldErrors).length > 0) {
                setPaymentFieldErrors(info.fieldErrors);
            }
        } finally {
            setPaymentSubmitting(false);
        }
    }

    function openWalkInModal() {
        setWalkInSessionId(sessionFilter || (walkInSessions[0] ? String(walkInSessions[0].id) : ""));
        setWalkInPatientUserId("");
        setWalkInSelectedPatient(null);
        setWalkInPatientQuery("");
        setWalkInPatientResults([]);
        setWalkInPatientSearchError("");
        setWalkInReason("");
        setWalkInFieldErrors({});
        setWalkInError("");
        setWalkInOpen(true);
    }

    async function handleWalkInPatientLookup() {
        const trimmed = walkInPatientQuery.trim();
        if (!trimmed) {
            setWalkInPatientResults([]);
            setWalkInPatientSearchError("Enter a patient name, NIC, phone, email, or user ID.");
            return;
        }
        setWalkInPatientSearching(true);
        setWalkInPatientSearchError("");
        try {
            const hits = await searchReceptionPatients(trimmed);
            setWalkInPatientResults(hits);
            if (hits.length === 0) {
                setWalkInPatientSearchError("No registered patients matched that search.");
            }
        } catch (error: unknown) {
            const info = extractManagerApiError(error, "Unable to search patients right now.");
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setWalkInPatientSearchError(info.message);
        } finally {
            setWalkInPatientSearching(false);
        }
    }

    async function handleWalkInSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (walkInSubmitting) {
            return;
        }

        const errors: Record<string, string> = {};
        const parsedSessionId = Number(walkInSessionId);
        const parsedPatientUserId = Number(walkInPatientUserId);

        if (!Number.isInteger(parsedSessionId) || parsedSessionId <= 0) {
            errors.sessionId = "Select an active clinic session.";
        }
        if (!Number.isInteger(parsedPatientUserId) || parsedPatientUserId <= 0) {
            errors.patientUserId = "Enter a valid positive patient user ID.";
        }
        if (walkInReason.trim().length > 500) {
            errors.reason = "Reason must not exceed 500 characters.";
        }

        setWalkInFieldErrors(errors);
        if (Object.keys(errors).length > 0) {
            return;
        }

        setWalkInSubmitting(true);
        setWalkInError("");
        try {
            const created = await createWalkInAppointment({
                sessionId: parsedSessionId,
                patientUserId: parsedPatientUserId,
                reason: walkInReason.trim() || "Walk-in consultation",
            });
            setBannerMessage(
                `Walk-in booked: Token #${created.appointmentNumber} for ${created.doctorName}.`,
            );
            setWalkInOpen(false);
            refreshQueue();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to create walk-in booking.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setWalkInError(info.message);
            if (Object.keys(info.fieldErrors).length > 0) {
                setWalkInFieldErrors(info.fieldErrors);
            }
        } finally {
            setWalkInSubmitting(false);
        }
    }

    function handleTokenSearchSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        const trimmed = tokenInput.trim();
        if (!trimmed) {
            setAppliedToken(undefined);
            setPage(0);
            return;
        }
        const parsed = Number(trimmed);
        if (Number.isInteger(parsed) && parsed > 0) {
            setAppliedToken(parsed);
            setPage(0);
        }
    }

    const visibleAppointments = appointmentsPage
        ? appointmentsPage.content.filter((row) => {
              const isPaid = row.paymentStatus.toLowerCase() === "paid";
              if (paymentFilter === "paid" && !isPaid) {
                  return false;
              }
              if (paymentFilter === "unpaid" && isPaid) {
                  return false;
              }
              const needle = patientTextFilter.trim().toLowerCase();
              if (needle) {
                  const hay = [
                      row.patientName ?? "",
                      row.patientPhone ?? "",
                      row.doctorName ?? "",
                      row.patientUserId != null ? String(row.patientUserId) : "",
                      String(row.appointmentNumber),
                  ]
                      .join(" ")
                      .toLowerCase();
                  return hay.includes(needle);
              }
              return true;
          })
        : [];
    const totalPages = appointmentsPage ? Math.max(appointmentsPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = appointmentsPage !== null && page + 1 < appointmentsPage.totalPages;
    const knownPaymentSessionFee = paymentTarget
        ? sessionsById.get(paymentTarget.sessionId)?.fee
        : undefined;

    const selectedSessionNumber = sessionFilter ? Number(sessionFilter) : null;
    const activeNowServing = selectedSessionNumber
        ? nowServingBySessionId[selectedSessionNumber] ?? null
        : null;

    return (
        <>
            <PageHeader
                title="Reception Queue"
                description="Check in arriving patients, collect cash/card payments, and issue walk-in tokens without exposing clinical records."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-reception-heading">
                <div className="staff-list-header">
                    <div>
                        <div className="flex flex-wrap items-center gap-2">
                            <h3 id="manager-reception-heading">Front-desk appointments</h3>
                            {activeNowServing !== null && (
                                <span className="booking-status !bg-emerald-50 !text-emerald-700">
                                    Live · Now Serving #{activeNowServing}
                                </span>
                            )}
                        </div>
                        <p className="text-sm text-slate-500">
                            Showing queue numbers, masked phone numbers, estimated times, and payment status.
                        </p>
                    </div>
                    <button
                        type="button"
                        className="primary-button"
                        onClick={openWalkInModal}
                    >
                        New Walk-in
                    </button>
                </div>

                <div className="grid gap-3 md:grid-cols-6">
                    <div className="staff-create-field">
                        <label htmlFor="reception-date-filter">Date</label>
                        <div className="flex gap-2">
                            <input
                                id="reception-date-filter"
                                type="date"
                                value={dateFilter}
                                onChange={(event) => {
                                    setDateFilter(event.target.value);
                                    setSessionFilter("");
                                    setPage(0);
                                }}
                            />
                            <button
                                type="button"
                                className="booking-button shrink-0"
                                onClick={() => {
                                    setDateFilter(getColomboToday());
                                    setSessionFilter("");
                                    setPage(0);
                                }}
                            >
                                Today
                            </button>
                        </div>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="reception-session-filter">Session</label>
                        <select
                            id="reception-session-filter"
                            value={sessionFilter}
                            onChange={(event) => {
                                setSessionFilter(event.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All sessions</option>
                            {sessions.map((session) => (
                                <option key={session.id} value={String(session.id)}>
                                    {session.doctorName} · {formatTimeShort(session.startTime)} ({session.sessionType})
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="reception-status-filter">Status</label>
                        <select
                            id="reception-status-filter"
                            value={statusFilter}
                            onChange={(event) => {
                                setStatusFilter(event.target.value as StatusFilter);
                                setPage(0);
                            }}
                        >
                            <option value="ALL">All statuses</option>
                            <option value="BOOKED">Booked</option>
                            <option value="ARRIVED">Arrived</option>
                            <option value="IN_CONSULTATION">In consultation</option>
                            <option value="COMPLETED">Completed</option>
                            <option value="CANCELLED">Cancelled</option>
                            <option value="NO_SHOW">No-show</option>
                        </select>
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="reception-payment-filter">Payment</label>
                        <select
                            id="reception-payment-filter"
                            value={paymentFilter}
                            onChange={(event) => setPaymentFilter(event.target.value as PaymentFilter)}
                        >
                            <option value="ALL">All payments</option>
                            <option value="paid">Paid</option>
                            <option value="unpaid">Unpaid</option>
                        </select>
                    </div>

                    <form className="staff-create-field" onSubmit={handleTokenSearchSubmit}>
                        <label htmlFor="reception-token-input">Token #</label>
                        <div className="flex gap-2">
                            <input
                                id="reception-token-input"
                                type="number"
                                min={1}
                                placeholder="Any"
                                value={tokenInput}
                                onChange={(event) => setTokenInput(event.target.value)}
                            />
                            <button type="submit" className="booking-button shrink-0">
                                Find
                            </button>
                        </div>
                    </form>

                    <div className="staff-create-field">
                        <label htmlFor="reception-patient-search">Patient / Doctor</label>
                        <input
                            id="reception-patient-search"
                            type="search"
                            placeholder="Name, phone, or user ID"
                            value={patientTextFilter}
                            onChange={(event) => setPatientTextFilter(event.target.value)}
                        />
                    </div>
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshQueue}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading reception queue...
                    </p>
                )}

                {!loading && !listError && visibleAppointments.length === 0 && (
                    <p className="booking-empty">
                        No appointments match the selected reception filters.
                    </p>
                )}

                {!loading && appointmentsPage && visibleAppointments.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Reception queue appointments
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Token</th>
                                        <th scope="col">Patient</th>
                                        <th scope="col">Doctor & Session</th>
                                        <th scope="col">Est. Time</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Payment</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {visibleAppointments.map((appointment) => {
                                        const normalizedPaymentStatus = appointment.paymentStatus.toLowerCase();
                                        const isPaid = normalizedPaymentStatus === "paid";
                                        const isRefunded = normalizedPaymentStatus === "refunded";
                                        const sessionInfo = sessionsById.get(appointment.sessionId);
                                        const isOnlineSession = sessionInfo
                                            ? sessionInfo.sessionType === "ONLINE"
                                            : appointment.roomNumber === null;
                                        const canMarkArrived =
                                            appointment.status === "BOOKED" && !isOnlineSession;
                                        const canRecordPayment =
                                            !isPaid
                                            && !isRefunded
                                            && appointment.status !== "CANCELLED"
                                            && appointment.status !== "NO_SHOW";

                                        return (
                                            <tr key={appointment.appointmentId}>
                                                <td data-label="Token" className="font-bold text-slate-900">
                                                    #{appointment.appointmentNumber}
                                                </td>
                                                <td data-label="Patient">
                                                    <div className="font-semibold text-slate-900">
                                                        {appointment.patientName ?? "Patient"}
                                                    </div>
                                                    <div className="text-xs text-slate-500">
                                                        {appointment.patientPhone ?? "Phone unavailable"}
                                                        {appointment.patientUserId !== null
                                                            ? ` · User #${appointment.patientUserId}`
                                                            : ""}
                                                    </div>
                                                </td>
                                                <td data-label="Doctor & Session">
                                                    <div className="font-medium">{appointment.doctorName}</div>
                                                    <div className="text-xs text-slate-500">
                                                        {appointment.sessionDate ?? "—"} ·{" "}
                                                        {formatTimeShort(appointment.sessionStartTime)} ·{" "}
                                                        {appointment.roomNumber
                                                            ? formatRoomLabel(appointment.roomNumber)
                                                            : sessionInfo?.sessionType === "ONLINE"
                                                              ? "Online"
                                                              : "—"}
                                                    </div>
                                                </td>
                                                <td data-label="Est. Time">
                                                    {formatEstimatedColomboTime(appointment.estimatedTime)}
                                                </td>
                                                <td data-label="Status">
                                                    <span
                                                        className={`booking-status ${appointmentStatusClass(
                                                            appointment.status,
                                                        )}`}
                                                    >
                                                        {appointment.status}
                                                    </span>
                                                </td>
                                                <td data-label="Payment">
                                                    <span
                                                        className={`booking-status ${
                                                            isPaid
                                                                ? "!bg-emerald-50 !text-emerald-700"
                                                                : isRefunded
                                                                    ? "!bg-slate-100 !text-slate-700"
                                                                    : "!bg-amber-50 !text-amber-700"
                                                        }`}
                                                    >
                                                        {normalizedPaymentStatus || "pending"}
                                                    </span>
                                                    {(isPaid || isRefunded) && appointment.amount !== null && (
                                                        <div className="mt-1 text-xs text-slate-600">
                                                            {formatLkr(appointment.amount)} ({appointment.paymentMethod ?? "—"})
                                                        </div>
                                                    )}
                                                </td>
                                                <td data-label="Actions">
                                                    <div className="booking-actions">
                                                        <button
                                                            type="button"
                                                            className="booking-button booking-button-primary"
                                                            disabled={!canMarkArrived || arrivingId !== null}
                                                            onClick={() => void handleMarkArrived(appointment)}
                                                        >
                                                            {arrivingId === appointment.appointmentId
                                                                ? "Updating..."
                                                                : "Mark Arrived"}
                                                        </button>
                                                        <button
                                                            type="button"
                                                            className="booking-button"
                                                            disabled={!canRecordPayment}
                                                            onClick={() => openPaymentModal(appointment)}
                                                        >
                                                            Record Payment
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
                                {appointmentsPage.totalElements} appointment
                                {appointmentsPage.totalElements === 1 ? "" : "s"}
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
                                    Page {appointmentsPage.page + 1} of {totalPages}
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

            {paymentTarget && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="payment-modal-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="payment-modal-title" className="text-lg font-semibold text-slate-900">
                            Record Payment · Token #{paymentTarget.appointmentNumber}
                        </h3>
                        <p className="mt-1 text-sm text-slate-500">
                            {paymentTarget.patientName ?? "Patient"} · {paymentTarget.doctorName}
                        </p>

                        {paymentError && (
                            <div className="staff-create-alert staff-create-alert-error mt-4" role="alert">
                                <p style={{ margin: 0 }}>{paymentError}</p>
                                {paymentSessionExpired && (
                                    <div style={{ marginTop: "8px" }}>
                                        <Link
                                            href="/login?next=%2Fstaff%2Fappointments"
                                            className="primary-button"
                                        >
                                            Sign in again
                                        </Link>
                                    </div>
                                )}
                            </div>
                        )}

                        <form className="mt-4 grid gap-4" onSubmit={handlePaymentSubmit} noValidate>
                            <div className="staff-create-field">
                                <label htmlFor="payment-amount-input">Session Fee (LKR)</label>
                                <input
                                    id="payment-amount-input"
                                    type="number"
                                    min="0"
                                    step="0.01"
                                    value={paymentAmount}
                                    readOnly={knownPaymentSessionFee !== undefined}
                                    onChange={(event) => {
                                        setPaymentAmount(event.target.value);
                                        setPaymentFieldErrors({});
                                    }}
                                    aria-invalid={Boolean(paymentFieldErrors.amount)}
                                    disabled={paymentSubmitting}
                                />
                                {paymentFieldErrors.amount && (
                                    <p className="staff-create-field-error">{paymentFieldErrors.amount}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="payment-method-select">Payment method</label>
                                <select
                                    id="payment-method-select"
                                    value={paymentMethod}
                                    onChange={(event) =>
                                        setPaymentMethod(event.target.value as ManagerPaymentMethod)
                                    }
                                    disabled={paymentSubmitting}
                                >
                                    <option value="CASH">CASH</option>
                                    <option value="CARD">CARD</option>
                                </select>
                                {paymentFieldErrors.paymentMethod && (
                                    <p className="staff-create-field-error">{paymentFieldErrors.paymentMethod}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="payment-status-select">Payment status</label>
                                <select
                                    id="payment-status-select"
                                    value={paymentStatusChoice}
                                    onChange={(event) =>
                                        setPaymentStatusChoice(event.target.value as "PAID" | "PENDING")
                                    }
                                    disabled={paymentSubmitting}
                                >
                                    <option value="PAID">PAID</option>
                                    <option value="PENDING">PENDING</option>
                                </select>
                                {paymentFieldErrors.paymentStatus && (
                                    <p className="staff-create-field-error">{paymentFieldErrors.paymentStatus}</p>
                                )}
                            </div>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={() => !paymentSubmitting && setPaymentTarget(null)}
                                    disabled={paymentSubmitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={paymentSubmitting}
                                >
                                    {paymentSubmitting ? "Recording..." : "Confirm payment"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {walkInOpen && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="walkin-modal-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="walkin-modal-title" className="text-lg font-semibold text-slate-900">
                            New Walk-in Booking
                        </h3>
                        <p className="mt-1 text-sm text-slate-500">
                            Assign the next sequential token for a registered patient.
                        </p>

                        {walkInError && (
                            <p className="staff-create-alert staff-create-alert-error mt-4" role="alert">
                                {walkInError}
                            </p>
                        )}

                        <form className="mt-4 grid gap-4" onSubmit={handleWalkInSubmit} noValidate>
                            <div className="staff-create-field">
                                <label htmlFor="walkin-session-select">Clinic session</label>
                                <select
                                    id="walkin-session-select"
                                    value={walkInSessionId}
                                    onChange={(event) => {
                                        setWalkInSessionId(event.target.value);
                                        setWalkInFieldErrors((current) => ({ ...current, sessionId: "" }));
                                    }}
                                    aria-invalid={Boolean(walkInFieldErrors.sessionId)}
                                    disabled={walkInSubmitting}
                                >
                                    <option value="">Select session</option>
                                    {walkInSessions.map((session) => (
                                        <option key={session.id} value={String(session.id)}>
                                            {session.doctorName} · {session.sessionDate} {formatTimeShort(session.startTime)} ({session.bookedCount}/{session.maxPatients})
                                        </option>
                                    ))}
                                </select>
                                {walkInFieldErrors.sessionId && (
                                    <p className="staff-create-field-error">{walkInFieldErrors.sessionId}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="walkin-patient-lookup">Find registered patient</label>
                                <div className="flex gap-2">
                                    <input
                                        id="walkin-patient-lookup"
                                        type="search"
                                        placeholder="Name, NIC, phone, email, or user ID"
                                        value={walkInPatientQuery}
                                        onChange={(event) => setWalkInPatientQuery(event.target.value)}
                                        onKeyDown={(event) => {
                                            if (event.key === "Enter") {
                                                event.preventDefault();
                                                void handleWalkInPatientLookup();
                                            }
                                        }}
                                        disabled={walkInSubmitting || walkInPatientSearching}
                                    />
                                    <button
                                        type="button"
                                        className="booking-button shrink-0"
                                        onClick={() => void handleWalkInPatientLookup()}
                                        disabled={walkInSubmitting || walkInPatientSearching}
                                    >
                                        {walkInPatientSearching ? "Searching..." : "Search"}
                                    </button>
                                </div>
                                {walkInPatientSearchError && (
                                    <p className="staff-create-field-error">{walkInPatientSearchError}</p>
                                )}
                                {walkInPatientResults.length > 0 && (
                                    <div
                                        className="mt-2 max-h-40 overflow-y-auto rounded-lg border border-slate-200 divide-y divide-slate-100"
                                        role="listbox"
                                        aria-label="Matching patients"
                                    >
                                        {walkInPatientResults.map((hit) => {
                                            const isSelected = walkInSelectedPatient?.userId === hit.userId;
                                            return (
                                                <button
                                                    key={hit.patientId}
                                                    type="button"
                                                    role="option"
                                                    aria-selected={isSelected}
                                                    className={`w-full px-3 py-2 text-left text-sm transition ${
                                                        isSelected
                                                            ? "bg-teal-50 text-teal-900 font-medium"
                                                            : "hover:bg-slate-50 text-slate-800"
                                                    }`}
                                                    onClick={() => {
                                                        setWalkInSelectedPatient(hit);
                                                        setWalkInPatientUserId(String(hit.userId));
                                                        setWalkInFieldErrors((current) => ({
                                                            ...current,
                                                            patientUserId: "",
                                                        }));
                                                    }}
                                                >
                                                    <div>{hit.fullName} (User #{hit.userId})</div>
                                                    <div className="text-xs text-slate-500">
                                                        {hit.maskedPhone ? `Phone: ${hit.maskedPhone}` : "No phone"}
                                                        {hit.maskedNic ? ` · NIC: ${hit.maskedNic}` : ""}
                                                    </div>
                                                </button>
                                            );
                                        })}
                                    </div>
                                )}
                                {walkInSelectedPatient && (
                                    <p className="mt-1 text-xs font-medium text-teal-700">
                                        Selected: {walkInSelectedPatient.fullName} (User #{walkInSelectedPatient.userId})
                                    </p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="walkin-patient-id-input">Patient user ID (auto-filled or direct)</label>
                                <input
                                    id="walkin-patient-id-input"
                                    type="number"
                                    min={1}
                                    placeholder="Registered customer user ID"
                                    value={walkInPatientUserId}
                                    onChange={(event) => {
                                        setWalkInPatientUserId(event.target.value);
                                        setWalkInSelectedPatient(null);
                                        setWalkInFieldErrors((current) => ({
                                            ...current,
                                            patientUserId: "",
                                        }));
                                    }}
                                    aria-invalid={Boolean(walkInFieldErrors.patientUserId)}
                                    disabled={walkInSubmitting}
                                />
                                {walkInFieldErrors.patientUserId && (
                                    <p className="staff-create-field-error">
                                        {walkInFieldErrors.patientUserId}
                                    </p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="walkin-reason-input">Visit note (optional)</label>
                                <input
                                    id="walkin-reason-input"
                                    type="text"
                                    maxLength={500}
                                    placeholder="Defaults to Walk-in consultation"
                                    value={walkInReason}
                                    onChange={(event) => {
                                        setWalkInReason(event.target.value);
                                        setWalkInFieldErrors((current) => ({ ...current, reason: "" }));
                                    }}
                                    disabled={walkInSubmitting}
                                />
                                {walkInFieldErrors.reason && (
                                    <p className="staff-create-field-error">{walkInFieldErrors.reason}</p>
                                )}
                            </div>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={() => !walkInSubmitting && setWalkInOpen(false)}
                                    disabled={walkInSubmitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={walkInSubmitting}
                                >
                                    {walkInSubmitting ? "Booking..." : "Create walk-in"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </>
    );
}
