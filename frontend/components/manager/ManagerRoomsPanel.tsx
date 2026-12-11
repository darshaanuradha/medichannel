"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    createRoom,
    extractManagerApiError,
    listRooms,
    updateRoom,
    updateRoomStatus,
    type ManagerRoom,
    type ManagerRoomRequest,
    type PageResponse,
} from "@/lib/manager-api";
import { formatRoomLabel } from "@/lib/public-discovery";

type ActiveFilter = "ALL" | "ACTIVE" | "INACTIVE";

interface RoomFormValues {
    roomNumber: string;
    location: string;
    active: boolean;
}

const EMPTY_FORM: RoomFormValues = {
    roomNumber: "",
    location: "",
    active: true,
};

const PAGE_SIZE = 20;

export default function ManagerRoomsPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [statusFilter, setStatusFilter] = useState<ActiveFilter>("ALL");
    const [searchInput, setSearchInput] = useState("");
    const [appliedSearch, setAppliedSearch] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);

    const [roomsPage, setRoomsPage] = useState<PageResponse<ManagerRoom> | null>(null);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");

    const [modalOpen, setModalOpen] = useState(false);
    const [editingRoom, setEditingRoom] = useState<ManagerRoom | null>(null);
    const [formValues, setFormValues] = useState<RoomFormValues>(EMPTY_FORM);
    const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
    const [formError, setFormError] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [statusUpdatingId, setStatusUpdatingId] = useState<number | null>(null);
    const [bannerMessage, setBannerMessage] = useState("");

    const refreshRooms = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;

        const activeParam =
            statusFilter === "ALL" ? undefined : statusFilter === "ACTIVE";

        void listRooms({
            page,
            size: PAGE_SIZE,
            active: activeParam,
            search: appliedSearch || undefined,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setRoomsPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Consultation rooms could not be loaded. Please try again.",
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
    }, [appliedSearch, page, refreshKey, router, statusFilter]);

    function openCreateModal() {
        setEditingRoom(null);
        setFormValues(EMPTY_FORM);
        setFieldErrors({});
        setFormError("");
        setModalOpen(true);
    }

    function openEditModal(room: ManagerRoom) {
        setEditingRoom(room);
        setFormValues({
            roomNumber: room.roomNumber,
            location: room.location ?? "",
            active: room.active,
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
        setEditingRoom(null);
        setFieldErrors({});
        setFormError("");
    }

    function validateForm(values: RoomFormValues): Record<string, string> {
        const errors: Record<string, string> = {};
        const roomNumber = values.roomNumber.trim();
        const location = values.location.trim();

        if (!roomNumber) {
            errors.roomNumber = "Room number is required.";
        } else if (roomNumber.length > 50) {
            errors.roomNumber = "Room number must not exceed 50 characters.";
        }
        if (location.length > 255) {
            errors.location = "Location must not exceed 255 characters.";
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

        const payload: ManagerRoomRequest = {
            roomNumber: formValues.roomNumber.trim(),
            location: formValues.location.trim() || null,
            active: formValues.active,
        };

        setSubmitting(true);
        try {
            if (editingRoom) {
                await updateRoom(editingRoom.id, payload);
                setBannerMessage(`${formatRoomLabel(payload.roomNumber)} was updated.`);
            } else {
                await createRoom(payload);
                setBannerMessage(`${formatRoomLabel(payload.roomNumber)} was created.`);
            }
            setModalOpen(false);
            setEditingRoom(null);
            setFormValues(EMPTY_FORM);
            setFieldErrors({});
            refreshRooms();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to save the consultation room. Please try again.",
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

    async function handleToggleStatus(room: ManagerRoom) {
        if (statusUpdatingId !== null) {
            return;
        }
        setStatusUpdatingId(room.id);
        setListError("");
        setBannerMessage("");
        try {
            const updated = await updateRoomStatus(room.id, !room.active);
            setBannerMessage(
                `${formatRoomLabel(updated.roomNumber)} is now ${updated.active ? "active" : "inactive"}.`,
            );
            refreshRooms();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to update the room status.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setListError(info.message);
        } finally {
            setStatusUpdatingId(null);
        }
    }

    function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setPage(0);
        setAppliedSearch(searchInput.trim());
    }

    const totalPages = roomsPage ? Math.max(roomsPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = roomsPage !== null && page + 1 < roomsPage.totalPages;

    return (
        <>
            <PageHeader
                title="Consultation Rooms"
                description="Manage physical clinic rooms without deleting historical schedules."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-rooms-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-rooms-heading">Room directory</h3>
                        <p className="text-sm text-slate-500">
                            Filter rooms by availability status or search by room number and floor location.
                        </p>
                    </div>
                    <button
                        type="button"
                        className="primary-button"
                        onClick={openCreateModal}
                    >
                        Add room
                    </button>
                </div>

                <div className="flex flex-wrap items-end justify-between gap-4">
                    <form className="flex flex-wrap items-end gap-3" onSubmit={handleSearchSubmit}>
                        <div className="staff-create-field">
                            <label htmlFor="rooms-search-input">Search</label>
                            <input
                                id="rooms-search-input"
                                type="search"
                                value={searchInput}
                                maxLength={150}
                                placeholder="Room number or location"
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
                        <label htmlFor="rooms-status-filter">Status</label>
                        <select
                            id="rooms-status-filter"
                            value={statusFilter}
                            onChange={(event) => {
                                setStatusFilter(event.target.value as ActiveFilter);
                                setPage(0);
                            }}
                        >
                            <option value="ALL">All statuses</option>
                            <option value="ACTIVE">Active</option>
                            <option value="INACTIVE">Inactive</option>
                        </select>
                    </div>
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshRooms}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading consultation rooms...
                    </p>
                )}

                {!loading && !listError && roomsPage && roomsPage.content.length === 0 && (
                    <p className="booking-empty">
                        No consultation rooms match the current filter.
                    </p>
                )}

                {!loading && roomsPage && roomsPage.content.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Consultation rooms list
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Room number</th>
                                        <th scope="col">Location</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {roomsPage.content.map((room) => (
                                        <tr key={room.id}>
                                            <td data-label="Room number" className="font-semibold">
                                                {room.roomNumber}
                                            </td>
                                            <td data-label="Location">
                                                {room.location || "—"}
                                            </td>
                                            <td data-label="Status">
                                                <span
                                                    className={`booking-status ${
                                                        room.active
                                                            ? ""
                                                            : "!bg-slate-100 !text-slate-600"
                                                    }`}
                                                >
                                                    {room.active ? "ACTIVE" : "INACTIVE"}
                                                </span>
                                            </td>
                                            <td data-label="Actions">
                                                <div className="booking-actions">
                                                    <button
                                                        type="button"
                                                        className="booking-button"
                                                        onClick={() => openEditModal(room)}
                                                        disabled={statusUpdatingId === room.id}
                                                    >
                                                        Edit
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className={
                                                            room.active
                                                                ? "booking-button booking-button-danger"
                                                                : "booking-button booking-button-primary"
                                                        }
                                                        disabled={statusUpdatingId !== null}
                                                        onClick={() => void handleToggleStatus(room)}
                                                    >
                                                        {statusUpdatingId === room.id
                                                            ? "Saving..."
                                                            : room.active
                                                              ? "Deactivate"
                                                              : "Activate"}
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
                                {roomsPage.totalElements} room{roomsPage.totalElements === 1 ? "" : "s"}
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
                                    Page {roomsPage.page + 1} of {totalPages}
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
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="room-modal-title"
                >
                    <div className="w-full max-w-lg rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <div className="mb-4 flex items-start justify-between gap-4">
                            <div>
                                <h3 id="room-modal-title" className="text-lg font-semibold text-slate-900">
                                    {editingRoom ? `Edit ${formatRoomLabel(editingRoom.roomNumber)}` : "Add Consultation Room"}
                                </h3>
                                <p className="mt-1 text-sm text-slate-500">
                                    Room numbers must be unique across the clinic.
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
                                <label htmlFor="room-number-input">Room number</label>
                                <input
                                    id="room-number-input"
                                    type="text"
                                    maxLength={50}
                                    value={formValues.roomNumber}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            roomNumber: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({ ...current, roomNumber: "" }));
                                    }}
                                    aria-invalid={Boolean(fieldErrors.roomNumber)}
                                    aria-describedby={fieldErrors.roomNumber ? "room-number-error" : undefined}
                                    disabled={submitting}
                                />
                                {fieldErrors.roomNumber && (
                                    <p id="room-number-error" className="staff-create-field-error">
                                        {fieldErrors.roomNumber}
                                    </p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="room-location-input">Location / floor</label>
                                <input
                                    id="room-location-input"
                                    type="text"
                                    maxLength={255}
                                    placeholder="e.g. Ground Floor, Wing A"
                                    value={formValues.location}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            location: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({ ...current, location: "" }));
                                    }}
                                    aria-invalid={Boolean(fieldErrors.location)}
                                    aria-describedby={fieldErrors.location ? "room-location-error" : undefined}
                                    disabled={submitting}
                                />
                                {fieldErrors.location && (
                                    <p id="room-location-error" className="staff-create-field-error">
                                        {fieldErrors.location}
                                    </p>
                                )}
                            </div>

                            <label className="flex items-center gap-2 text-sm font-medium text-slate-700">
                                <input
                                    type="checkbox"
                                    checked={formValues.active}
                                    onChange={(event) =>
                                        setFormValues((current) => ({
                                            ...current,
                                            active: event.target.checked,
                                        }))
                                    }
                                    disabled={submitting}
                                />
                                Active for clinic session scheduling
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
                                        : editingRoom
                                          ? "Save changes"
                                          : "Create room"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </>
    );
}
