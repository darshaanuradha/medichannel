"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    approveFeedback,
    deleteFeedback,
    extractManagerApiError,
    hideFeedback,
    listDoctors,
    listFeedback,
    type ManagerDoctor,
    type ManagerFeedback,
    type ManagerFeedbackStatus,
    type PageResponse,
} from "@/lib/manager-api";

type FeedbackStatusFilter = "ALL" | "pending" | "approved" | "hidden";

const PAGE_SIZE = 20;

function formatColomboTimestamp(iso: string): string {
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) {
        return "—";
    }
    return new Intl.DateTimeFormat("en-LK", {
        timeZone: "Asia/Colombo",
        year: "numeric",
        month: "short",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
    }).format(date);
}

function renderStars(rating: number): string {
    const clamped = Math.min(Math.max(Math.round(rating), 0), 5);
    return `${"★".repeat(clamped)}${"☆".repeat(5 - clamped)}`;
}

function feedbackBadgeClass(status: ManagerFeedbackStatus): string {
    switch (status) {
        case "approved":
            return "!bg-emerald-50 !text-emerald-700";
        case "hidden":
        case "rejected":
            return "!bg-slate-100 !text-slate-700";
        default:
            return "!bg-amber-50 !text-amber-700";
    }
}

export default function ManagerFeedbackPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [statusFilter, setStatusFilter] = useState<FeedbackStatusFilter>("ALL");
    const [doctorFilter, setDoctorFilter] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);

    const [feedbackPage, setFeedbackPage] = useState<PageResponse<ManagerFeedback> | null>(null);
    const [doctors, setDoctors] = useState<ManagerDoctor[]>([]);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");
    const [bannerMessage, setBannerMessage] = useState("");
    const [moderatingId, setModeratingId] = useState<number | null>(null);

    const [deleteTarget, setDeleteTarget] = useState<ManagerFeedback | null>(null);
    const [deleteError, setDeleteError] = useState("");
    const [deleting, setDeleting] = useState(false);

    const refreshFeedback = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;
        void listDoctors({ page: 0, size: 100 })
            .then((response) => {
                if (activeRequest) {
                    setDoctors(response.content);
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

        void listFeedback({
            page,
            size: PAGE_SIZE,
            status: statusFilter === "ALL" ? undefined : statusFilter,
            doctorId: doctorFilter ? Number(doctorFilter) : undefined,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setFeedbackPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Customer feedback could not be loaded. Please try again.",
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
    }, [doctorFilter, page, refreshKey, router, statusFilter]);

    async function handleModerate(item: ManagerFeedback, action: "approve" | "hide") {
        if (moderatingId !== null) {
            return;
        }
        setModeratingId(item.id);
        setListError("");
        setBannerMessage("");
        try {
            const updated =
                action === "approve"
                    ? await approveFeedback(item.id)
                    : await hideFeedback(item.id);
            setFeedbackPage((current) =>
                current
                    ? {
                          ...current,
                          content: current.content.map((row) =>
                              row.id === updated.id ? updated : row,
                          ),
                      }
                    : current,
            );
            setBannerMessage(
                `Feedback #${updated.id} for ${updated.doctorName} is now ${updated.status}.`,
            );
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                `Unable to ${action} feedback.`,
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setListError(info.message);
        } finally {
            setModeratingId(null);
        }
    }

    async function handleDeleteConfirm() {
        if (!deleteTarget || deleting) {
            return;
        }
        setDeleting(true);
        setDeleteError("");
        try {
            await deleteFeedback(deleteTarget.id);
            setBannerMessage(`Feedback #${deleteTarget.id} was deleted.`);
            setDeleteTarget(null);
            refreshFeedback();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to delete feedback.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setDeleteError(info.message);
        } finally {
            setDeleting(false);
        }
    }

    const totalPages = feedbackPage ? Math.max(feedbackPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = feedbackPage !== null && page + 1 < feedbackPage.totalPages;

    return (
        <>
            <PageHeader
                title="Feedback Moderation"
                description="Approve, hide, or remove submitted appointment reviews without exposing private clinical data."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-feedback-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-feedback-heading">Submitted patient feedback</h3>
                        <p className="text-sm text-slate-500">
                            Only approved reviews appear on public doctor pages.
                        </p>
                    </div>

                    <div className="flex flex-wrap gap-3">
                        <div className="staff-list-filter">
                            <label htmlFor="feedback-doctor-filter">Doctor</label>
                            <select
                                id="feedback-doctor-filter"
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

                        <div className="staff-list-filter">
                            <label htmlFor="feedback-status-filter">Moderation status</label>
                            <select
                                id="feedback-status-filter"
                                value={statusFilter}
                                onChange={(event) => {
                                    setStatusFilter(event.target.value as FeedbackStatusFilter);
                                    setPage(0);
                                }}
                            >
                                <option value="ALL">All statuses</option>
                                <option value="pending">Pending</option>
                                <option value="approved">Approved</option>
                                <option value="hidden">Hidden</option>
                            </select>
                        </div>
                    </div>
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshFeedback}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading submitted feedback...
                    </p>
                )}

                {!loading && !listError && feedbackPage && feedbackPage.content.length === 0 && (
                    <p className="booking-empty">
                        No feedback entries match the selected filters.
                    </p>
                )}

                {!loading && feedbackPage && feedbackPage.content.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Feedback moderation queue
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Doctor</th>
                                        <th scope="col">Patient</th>
                                        <th scope="col">Rating & Comment</th>
                                        <th scope="col">Submitted</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {feedbackPage.content.map((item) => (
                                        <tr key={item.id}>
                                            <td data-label="Doctor">
                                                <div className="font-semibold text-slate-900">
                                                    {item.doctorName}
                                                </div>
                                                <div className="text-xs text-slate-500">
                                                    {item.specialisationName}
                                                </div>
                                            </td>
                                            <td data-label="Patient">
                                                {item.patientName ?? "Patient"}
                                            </td>
                                            <td data-label="Rating & Comment">
                                                <div
                                                    className="font-semibold text-amber-600"
                                                    aria-label={`Rated ${item.rating} out of 5`}
                                                >
                                                    {renderStars(item.rating)}{" "}
                                                    <span className="text-xs text-slate-600">
                                                        ({item.rating}/5)
                                                    </span>
                                                </div>
                                                <p className="mt-1 text-sm text-slate-700">
                                                    {item.comment || "No written comment"}
                                                </p>
                                            </td>
                                            <td data-label="Submitted">
                                                {formatColomboTimestamp(item.createdAt)}
                                            </td>
                                            <td data-label="Status">
                                                <span
                                                    className={`booking-status ${feedbackBadgeClass(
                                                        item.status,
                                                    )}`}
                                                >
                                                    {item.status.toUpperCase()}
                                                </span>
                                            </td>
                                            <td data-label="Actions">
                                                <div className="booking-actions">
                                                    <button
                                                        type="button"
                                                        className="booking-button booking-button-primary"
                                                        disabled={
                                                            item.status === "approved" ||
                                                            moderatingId !== null
                                                        }
                                                        onClick={() => void handleModerate(item, "approve")}
                                                    >
                                                        {moderatingId === item.id ? "Saving..." : "Approve"}
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="booking-button"
                                                        disabled={
                                                            item.status === "hidden" ||
                                                            moderatingId !== null
                                                        }
                                                        onClick={() => void handleModerate(item, "hide")}
                                                    >
                                                        Hide
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="booking-button booking-button-danger"
                                                        disabled={moderatingId !== null}
                                                        onClick={() => {
                                                            setDeleteError("");
                                                            setDeleteTarget(item);
                                                        }}
                                                    >
                                                        Delete
                                                    </button>
                                                </div>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        <div className="staff-pagination">
                            <p aria-live="polite">
                                {feedbackPage.totalElements} review
                                {feedbackPage.totalElements === 1 ? "" : "s"}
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
                                    Page {feedbackPage.page + 1} of {totalPages}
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

            {deleteTarget && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="feedback-delete-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="feedback-delete-title" className="text-lg font-semibold text-slate-900">
                            Delete Feedback #{deleteTarget.id}?
                        </h3>
                        <p className="mt-2 text-sm text-slate-600">
                            This permanently deletes the review for {deleteTarget.doctorName}. Consider using{" "}
                            <strong>Hide</strong> if you want to retain the moderation record.
                        </p>

                        {deleteError && (
                            <p className="staff-create-alert staff-create-alert-error mt-4" role="alert">
                                {deleteError}
                            </p>
                        )}

                        <div className="mt-5 flex justify-end gap-3">
                            <button
                                type="button"
                                className="secondary-button"
                                onClick={() => !deleting && setDeleteTarget(null)}
                                disabled={deleting}
                            >
                                Cancel
                            </button>
                            <button
                                type="button"
                                className="booking-button booking-button-danger"
                                onClick={() => void handleDeleteConfirm()}
                                disabled={deleting}
                            >
                                {deleting ? "Deleting..." : "Confirm delete"}
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </>
    );
}
