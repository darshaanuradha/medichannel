"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    createNotice,
    deleteNotice,
    extractManagerApiError,
    listNotices,
    publishNotice,
    updateNotice,
    type ManagerNotice,
    type ManagerNoticeRequest,
    type PageResponse,
} from "@/lib/manager-api";

type PublishedFilter = "ALL" | "PUBLISHED" | "DRAFT";

interface NoticeFormValues {
    title: string;
    content: string;
    published: boolean;
}

const EMPTY_FORM: NoticeFormValues = {
    title: "",
    content: "",
    published: false,
};

const PAGE_SIZE = 20;

function formatColomboTimestamp(iso: string | null): string {
    if (!iso) {
        return "—";
    }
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

export default function ManagerNoticesPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [publishedFilter, setPublishedFilter] = useState<PublishedFilter>("ALL");
    const [searchInput, setSearchInput] = useState("");
    const [appliedSearch, setAppliedSearch] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);

    const [noticesPage, setNoticesPage] = useState<PageResponse<ManagerNotice> | null>(null);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");
    const [bannerMessage, setBannerMessage] = useState("");

    const [modalOpen, setModalOpen] = useState(false);
    const [editingNotice, setEditingNotice] = useState<ManagerNotice | null>(null);
    const [formValues, setFormValues] = useState<NoticeFormValues>(EMPTY_FORM);
    const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
    const [formError, setFormError] = useState("");
    const [submitting, setSubmitting] = useState(false);

    const [publishingId, setPublishingId] = useState<number | null>(null);
    const [deleteTarget, setDeleteTarget] = useState<ManagerNotice | null>(null);
    const [deleteError, setDeleteError] = useState("");
    const [deleting, setDeleting] = useState(false);

    const refreshNotices = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;

        const publishedParam =
            publishedFilter === "ALL" ? undefined : publishedFilter === "PUBLISHED";

        void listNotices({
            page,
            size: PAGE_SIZE,
            published: publishedParam,
            search: appliedSearch || undefined,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setNoticesPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Hospital notices could not be loaded. Please try again.",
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
    }, [appliedSearch, page, publishedFilter, refreshKey, router]);

    function openCreateModal() {
        setEditingNotice(null);
        setFormValues(EMPTY_FORM);
        setFieldErrors({});
        setFormError("");
        setModalOpen(true);
    }

    function openEditModal(notice: ManagerNotice) {
        setEditingNotice(notice);
        setFormValues({
            title: notice.title,
            content: notice.content,
            published: notice.published,
        });
        setFieldErrors({});
        setFormError("");
        setModalOpen(true);
    }

    function closeModal() {
        if (submitting) {
            return;
        }
        setModalOpen(false);
        setEditingNotice(null);
        setFieldErrors({});
        setFormError("");
    }

    function validateForm(values: NoticeFormValues): Record<string, string> {
        const errors: Record<string, string> = {};
        const title = values.title.trim();
        const content = values.content.trim();

        if (!title) {
            errors.title = "Notice title is required.";
        } else if (title.length > 255) {
            errors.title = "Notice title must not exceed 255 characters.";
        }
        if (!content) {
            errors.content = "Notice content is required.";
        } else if (content.length > 10000) {
            errors.content = "Notice content must not exceed 10000 characters.";
        }
        return errors;
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (submitting) {
            return;
        }

        setFormError("");
        const validationErrors = validateForm(formValues);
        setFieldErrors(validationErrors);
        if (Object.keys(validationErrors).length > 0) {
            return;
        }

        const payload: ManagerNoticeRequest = {
            title: formValues.title.trim(),
            content: formValues.content.trim(),
            published: formValues.published,
        };

        setSubmitting(true);
        try {
            if (editingNotice) {
                const updated = await updateNotice(editingNotice.id, payload);
                setBannerMessage(`Notice "${updated.title}" was updated.`);
            } else {
                const created = await createNotice(payload);
                setBannerMessage(
                    `Notice "${created.title}" was created (${created.published ? "Published" : "Draft"}).`,
                );
            }
            setModalOpen(false);
            setEditingNotice(null);
            setFormValues(EMPTY_FORM);
            setFieldErrors({});
            refreshNotices();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to save the notice. Please try again.",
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
            setSubmitting(false);
        }
    }

    async function handleTogglePublish(notice: ManagerNotice) {
        if (publishingId !== null) {
            return;
        }
        setPublishingId(notice.id);
        setListError("");
        setBannerMessage("");
        try {
            const updated = await publishNotice(notice.id, !notice.published);
            setNoticesPage((current) =>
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
                `Notice "${updated.title}" is now ${updated.published ? "published" : "unpublished (draft)"}.`,
            );
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to change notice publication status.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setListError(info.message);
        } finally {
            setPublishingId(null);
        }
    }

    async function handleDeleteConfirm() {
        if (!deleteTarget || deleting) {
            return;
        }
        setDeleting(true);
        setDeleteError("");
        try {
            await deleteNotice(deleteTarget.id);
            setBannerMessage(`Notice "${deleteTarget.title}" was deleted.`);
            setDeleteTarget(null);
            refreshNotices();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to delete notice.",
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

    function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setPage(0);
        setAppliedSearch(searchInput.trim());
    }

    const totalPages = noticesPage ? Math.max(noticesPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = noticesPage !== null && page + 1 < noticesPage.totalPages;

    return (
        <>
            <PageHeader
                title="Hospital Notices"
                description="Draft, publish, update, and remove public hospital announcements."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-notices-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-notices-heading">Announcements directory</h3>
                        <p className="text-sm text-slate-500">
                            Only published notices are visible on public patient pages.
                        </p>
                    </div>
                    <button type="button" className="primary-button" onClick={openCreateModal}>
                        New notice
                    </button>
                </div>

                <div className="flex flex-wrap items-end justify-between gap-4">
                    <form className="flex flex-wrap items-end gap-3" onSubmit={handleSearchSubmit}>
                        <div className="staff-create-field">
                            <label htmlFor="notices-search-input">Search</label>
                            <input
                                id="notices-search-input"
                                type="search"
                                value={searchInput}
                                maxLength={150}
                                placeholder="Title or notice content"
                                onChange={(event) => setSearchInput(event.target.value)}
                            />
                        </div>
                        <button type="submit" className="booking-button">
                            Search
                        </button>
                        {appliedSearch && (
                            <button
                                type="button"
                                className="booking-button"
                                onClick={() => {
                                    setSearchInput("");
                                    setAppliedSearch("");
                                    setPage(0);
                                }}
                            >
                                Clear
                            </button>
                        )}
                    </form>

                    <div className="staff-list-filter">
                        <label htmlFor="notices-published-filter">Status</label>
                        <select
                            id="notices-published-filter"
                            value={publishedFilter}
                            onChange={(event) => {
                                setPublishedFilter(event.target.value as PublishedFilter);
                                setPage(0);
                            }}
                        >
                            <option value="ALL">All notices</option>
                            <option value="PUBLISHED">Published</option>
                            <option value="DRAFT">Draft</option>
                        </select>
                    </div>
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshNotices}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading hospital notices...
                    </p>
                )}

                {!loading && !listError && noticesPage && noticesPage.content.length === 0 && (
                    <p className="booking-empty">
                        No hospital notices match the current filter.
                    </p>
                )}

                {!loading && noticesPage && noticesPage.content.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Hospital notices list
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Title & Content</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Published / Created</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {noticesPage.content.map((notice) => (
                                        <tr key={notice.id}>
                                            <td data-label="Title & Content">
                                                <div className="font-semibold text-slate-900">
                                                    {notice.title}
                                                </div>
                                                <p className="mt-1 line-clamp-2 text-xs text-slate-600">
                                                    {notice.content}
                                                </p>
                                            </td>
                                            <td data-label="Status">
                                                <span
                                                    className={`booking-status ${
                                                        notice.published
                                                            ? "!bg-emerald-50 !text-emerald-700"
                                                            : "!bg-slate-100 !text-slate-700"
                                                    }`}
                                                >
                                                    {notice.published ? "PUBLISHED" : "DRAFT"}
                                                </span>
                                            </td>
                                            <td data-label="Published / Created">
                                                {formatColomboTimestamp(
                                                    notice.publishedAt ?? notice.createdAt,
                                                )}
                                            </td>
                                            <td data-label="Actions">
                                                <div className="booking-actions">
                                                    <button
                                                        type="button"
                                                        className={
                                                            notice.published
                                                                ? "booking-button"
                                                                : "booking-button booking-button-primary"
                                                        }
                                                        disabled={publishingId !== null}
                                                        onClick={() => void handleTogglePublish(notice)}
                                                    >
                                                        {publishingId === notice.id
                                                            ? "Saving..."
                                                            : notice.published
                                                              ? "Unpublish"
                                                              : "Publish"}
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="booking-button"
                                                        onClick={() => openEditModal(notice)}
                                                    >
                                                        Edit
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="booking-button booking-button-danger"
                                                        onClick={() => {
                                                            setDeleteError("");
                                                            setDeleteTarget(notice);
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
                                {noticesPage.totalElements} notice
                                {noticesPage.totalElements === 1 ? "" : "s"}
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
                                    Page {noticesPage.page + 1} of {totalPages}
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

            {modalOpen && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="notice-modal-title"
                >
                    <div className="w-full max-w-xl rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <div className="mb-4 flex items-start justify-between gap-4">
                            <div>
                                <h3 id="notice-modal-title" className="text-lg font-semibold text-slate-900">
                                    {editingNotice ? "Edit Notice" : "Create Notice"}
                                </h3>
                                <p className="mt-1 text-sm text-slate-500">
                                    Publish immediately or save as a draft for later review.
                                </p>
                            </div>
                            <button
                                type="button"
                                className="booking-button"
                                onClick={closeModal}
                                disabled={submitting}
                            >
                                Close
                            </button>
                        </div>

                        {formError && (
                            <p className="staff-create-alert staff-create-alert-error mb-4" role="alert">
                                {formError}
                            </p>
                        )}

                        <form className="grid gap-4" onSubmit={handleSubmit} noValidate>
                            <div className="staff-create-field">
                                <label htmlFor="notice-title-input">Title</label>
                                <input
                                    id="notice-title-input"
                                    type="text"
                                    maxLength={255}
                                    value={formValues.title}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            title: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({ ...current, title: "" }));
                                    }}
                                    aria-invalid={Boolean(fieldErrors.title)}
                                    disabled={submitting}
                                />
                                {fieldErrors.title && (
                                    <p className="staff-create-field-error">{fieldErrors.title}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="notice-content-input">Content</label>
                                <textarea
                                    id="notice-content-input"
                                    rows={5}
                                    maxLength={10000}
                                    className="w-full rounded-lg border border-slate-200 p-3 text-sm"
                                    value={formValues.content}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            content: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({ ...current, content: "" }));
                                    }}
                                    aria-invalid={Boolean(fieldErrors.content)}
                                    disabled={submitting}
                                />
                                {fieldErrors.content && (
                                    <p className="staff-create-field-error">{fieldErrors.content}</p>
                                )}
                            </div>

                            <label className="flex items-center gap-2 text-sm font-medium text-slate-700">
                                <input
                                    type="checkbox"
                                    checked={formValues.published}
                                    onChange={(event) =>
                                        setFormValues((current) => ({
                                            ...current,
                                            published: event.target.checked,
                                        }))
                                    }
                                    disabled={submitting}
                                />
                                Publish immediately to public notices
                            </label>

                            <div className="mt-2 flex justify-end gap-3">
                                <button
                                    type="button"
                                    className="secondary-button"
                                    onClick={closeModal}
                                    disabled={submitting}
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    className="primary-button"
                                    disabled={submitting}
                                >
                                    {submitting
                                        ? "Saving..."
                                        : editingNotice
                                          ? "Save changes"
                                          : "Save notice"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {deleteTarget && (
                <div
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="notice-delete-title"
                >
                    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <h3 id="notice-delete-title" className="text-lg font-semibold text-slate-900">
                            Delete Notice?
                        </h3>
                        <p className="mt-2 text-sm text-slate-600">
                            Are you sure you want to permanently delete &ldquo;{deleteTarget.title}&rdquo;?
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
