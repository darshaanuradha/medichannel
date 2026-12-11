"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import {
    createDoctor,
    extractManagerApiError,
    listDoctors,
    listEligibleDoctorUsers,
    listSpecialisations,
    updateDoctor,
    updateDoctorStatus,
    type EligibleDoctorUser,
    type ManagerDoctor,
    type ManagerSpecialisation,
    type PageResponse,
} from "@/lib/manager-api";

type ActiveFilter = "ALL" | "ACTIVE" | "INACTIVE";

interface DoctorFormValues {
    userId: string;
    specialisationId: string;
    displayName: string;
    slmcNumber: string;
    qualifications: string;
    consultationFee: string;
    bio: string;
    active: boolean;
}

const EMPTY_FORM: DoctorFormValues = {
    userId: "",
    specialisationId: "",
    displayName: "",
    slmcNumber: "",
    qualifications: "",
    consultationFee: "",
    bio: "",
    active: true,
};

const PAGE_SIZE = 20;

function formatFee(fee: number): string {
    return `LKR ${fee.toLocaleString("en-LK", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })}`;
}

export default function ManagerDoctorsPanel() {
    const router = useRouter();
    const [page, setPage] = useState(0);
    const [statusFilter, setStatusFilter] = useState<ActiveFilter>("ALL");
    const [specialisationFilter, setSpecialisationFilter] = useState<string>("");
    const [searchInput, setSearchInput] = useState("");
    const [appliedSearch, setAppliedSearch] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);

    const [doctorsPage, setDoctorsPage] = useState<PageResponse<ManagerDoctor> | null>(null);
    const [specialisations, setSpecialisations] = useState<ManagerSpecialisation[]>([]);
    const [eligibleUsers, setEligibleUsers] = useState<EligibleDoctorUser[]>([]);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState("");

    const [modalOpen, setModalOpen] = useState(false);
    const [editingDoctor, setEditingDoctor] = useState<ManagerDoctor | null>(null);
    const [formValues, setFormValues] = useState<DoctorFormValues>(EMPTY_FORM);
    const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
    const [formError, setFormError] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [loadingEligible, setLoadingEligible] = useState(false);
    const [statusUpdatingId, setStatusUpdatingId] = useState<number | null>(null);
    const [bannerMessage, setBannerMessage] = useState("");

    const refreshDoctors = useCallback(() => {
        setLoading(true);
        setListError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;
        void listSpecialisations({ page: 0, size: 100 })
            .then((response) => {
                if (activeRequest) {
                    setSpecialisations(response.content);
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

        const activeParam =
            statusFilter === "ALL" ? undefined : statusFilter === "ACTIVE";
        const specIdParam = specialisationFilter ? Number(specialisationFilter) : undefined;

        void listDoctors({
            page,
            size: PAGE_SIZE,
            active: activeParam,
            specialisationId: specIdParam,
            search: appliedSearch || undefined,
        })
            .then((response) => {
                if (activeRequest) {
                    setListError("");
                    setDoctorsPage(response);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Doctor profiles could not be loaded. Please try again.",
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
    }, [appliedSearch, page, refreshKey, router, specialisationFilter, statusFilter]);

    async function openCreateModal() {
        setEditingDoctor(null);
        setFormValues(EMPTY_FORM);
        setFieldErrors({});
        setFormError("");
        setModalOpen(true);
        setLoadingEligible(true);
        try {
            const users = await listEligibleDoctorUsers();
            setEligibleUsers(users);
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to load eligible DOCTOR accounts.",
            );
            if (info.unauthorized) {
                router.replace("/login");
                router.refresh();
                return;
            }
            setFormError(info.message);
        } finally {
            setLoadingEligible(false);
        }
    }

    function openEditModal(doctor: ManagerDoctor) {
        setEditingDoctor(doctor);
        setFormValues({
            userId: String(doctor.userId),
            specialisationId: String(doctor.specialisationId),
            displayName: doctor.displayName,
            slmcNumber: doctor.slmcNumber,
            qualifications: doctor.qualifications ?? "",
            consultationFee: doctor.consultationFee.toFixed(2),
            bio: doctor.bio ?? "",
            active: doctor.active,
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
        setEditingDoctor(null);
        setFieldErrors({});
        setFormError("");
    }

    function handleSelectEligibleUser(userIdValue: string) {
        const picked = eligibleUsers.find((user) => String(user.id) === userIdValue);
        setFormValues((current) => ({
            ...current,
            userId: userIdValue,
            displayName:
                !current.displayName.trim() && picked?.displayName
                    ? picked.displayName
                    : current.displayName,
        }));
        setFieldErrors((current) => ({ ...current, userId: "" }));
    }

    function validateForm(values: DoctorFormValues, isCreate: boolean): Record<string, string> {
        const errors: Record<string, string> = {};
        if (isCreate && (!values.userId || Number(values.userId) <= 0)) {
            errors.userId = "Select an eligible DOCTOR user account.";
        }
        if (!values.specialisationId || Number(values.specialisationId) <= 0) {
            errors.specialisationId = "Select a medical specialisation.";
        }
        const displayName = values.displayName.trim();
        if (!displayName) {
            errors.displayName = "Display name is required.";
        } else if (displayName.length > 200) {
            errors.displayName = "Display name must not exceed 200 characters.";
        }
        const slmcNumber = values.slmcNumber.trim();
        if (!slmcNumber) {
            errors.slmcNumber = "SLMC number is required.";
        } else if (slmcNumber.length > 80) {
            errors.slmcNumber = "SLMC number must not exceed 80 characters.";
        }
        const feeText = values.consultationFee.trim();
        if (!feeText) {
            errors.consultationFee = "Consultation fee is required.";
        } else if (!/^\d{1,10}(\.\d{1,2})?$/.test(feeText) || Number(feeText) < 0) {
            errors.consultationFee = "Enter a valid LKR amount (e.g. 2500.00).";
        }
        return errors;
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (submitting) {
            return;
        }

        setFormError("");
        const isCreate = editingDoctor === null;
        const validationErrors = validateForm(formValues, isCreate);
        setFieldErrors(validationErrors);
        if (Object.keys(validationErrors).length > 0) {
            return;
        }

        setSubmitting(true);
        try {
            const feeNumber = Number(formValues.consultationFee.trim());
            if (editingDoctor) {
                const updated = await updateDoctor(editingDoctor.id, {
                    specialisationId: Number(formValues.specialisationId),
                    displayName: formValues.displayName.trim(),
                    slmcNumber: formValues.slmcNumber.trim(),
                    qualifications: formValues.qualifications.trim() || null,
                    consultationFee: feeNumber,
                    bio: formValues.bio.trim() || null,
                    active: formValues.active,
                });
                setBannerMessage(`Doctor profile for ${updated.displayName} was updated.`);
            } else {
                const created = await createDoctor({
                    userId: Number(formValues.userId),
                    specialisationId: Number(formValues.specialisationId),
                    displayName: formValues.displayName.trim(),
                    slmcNumber: formValues.slmcNumber.trim(),
                    qualifications: formValues.qualifications.trim() || null,
                    consultationFee: feeNumber,
                    bio: formValues.bio.trim() || null,
                    active: formValues.active,
                });
                setBannerMessage(`Doctor profile for ${created.displayName} was created.`);
            }
            setModalOpen(false);
            setEditingDoctor(null);
            setFormValues(EMPTY_FORM);
            setFieldErrors({});
            refreshDoctors();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to save the doctor profile. Please try again.",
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

    async function handleToggleStatus(doctor: ManagerDoctor) {
        if (statusUpdatingId !== null) {
            return;
        }
        setStatusUpdatingId(doctor.id);
        setListError("");
        setBannerMessage("");
        try {
            const updated = await updateDoctorStatus(doctor.id, !doctor.active);
            setBannerMessage(
                `${updated.displayName} is now ${updated.active ? "active" : "inactive"}.`,
            );
            refreshDoctors();
        } catch (error: unknown) {
            const info = extractManagerApiError(
                error,
                "Unable to update the doctor profile status.",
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

    const selectableSpecialisations = specialisations.filter(
        (spec) => spec.active || (editingDoctor !== null && spec.id === editingDoctor.specialisationId),
    );
    const totalPages = doctorsPage ? Math.max(doctorsPage.totalPages, 1) : 1;
    const hasPreviousPage = page > 0;
    const hasNextPage = doctorsPage !== null && page + 1 < doctorsPage.totalPages;

    return (
        <>
            <PageHeader
                title="Doctor Profiles"
                description="Link activated DOCTOR accounts to specialisations, SLMC numbers, and LKR fees."
            />

            {bannerMessage && (
                <p className="booking-notice booking-notice-success" role="status">
                    {bannerMessage}
                </p>
            )}

            <section className="content-panel booking-panel" aria-labelledby="manager-doctors-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="manager-doctors-heading">Registered doctors</h3>
                        <p className="text-sm text-slate-500">
                            Filter by specialisation or active status without deleting historical records.
                        </p>
                    </div>
                    <button
                        type="button"
                        className="primary-button"
                        onClick={() => void openCreateModal()}
                    >
                        Create doctor profile
                    </button>
                </div>

                <div className="flex flex-wrap items-end justify-between gap-4">
                    <form className="flex flex-wrap items-end gap-3" onSubmit={handleSearchSubmit}>
                        <div className="staff-create-field">
                            <label htmlFor="doctors-search-input">Search</label>
                            <input
                                id="doctors-search-input"
                                type="search"
                                value={searchInput}
                                maxLength={150}
                                placeholder="Doctor name or SLMC number"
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

                    <div className="flex flex-wrap gap-3">
                        <div className="staff-list-filter">
                            <label htmlFor="doctors-spec-filter">Specialisation</label>
                            <select
                                id="doctors-spec-filter"
                                value={specialisationFilter}
                                onChange={(event) => {
                                    setSpecialisationFilter(event.target.value);
                                    setPage(0);
                                }}
                            >
                                <option value="">All specialisations</option>
                                {specialisations.map((spec) => (
                                    <option key={spec.id} value={String(spec.id)}>
                                        {spec.name}
                                        {spec.active ? "" : " (Inactive)"}
                                    </option>
                                ))}
                            </select>
                        </div>

                        <div className="staff-list-filter">
                            <label htmlFor="doctors-status-filter">Status</label>
                            <select
                                id="doctors-status-filter"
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
                </div>

                {listError && (
                    <div className="staff-list-error" role="alert">
                        <p>{listError}</p>
                        <button type="button" className="booking-button" onClick={refreshDoctors}>
                            Retry
                        </button>
                    </div>
                )}

                {loading && (
                    <p className="staff-list-state" role="status">
                        Loading doctor profiles...
                    </p>
                )}

                {!loading && !listError && doctorsPage && doctorsPage.content.length === 0 && (
                    <p className="booking-empty">
                        No doctor profiles match the current filters.
                    </p>
                )}

                {!loading && doctorsPage && doctorsPage.content.length > 0 && (
                    <>
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Doctor profiles directory
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Doctor</th>
                                        <th scope="col">Specialisation</th>
                                        <th scope="col">SLMC number</th>
                                        <th scope="col">Qualifications</th>
                                        <th scope="col">Fee</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Actions</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {doctorsPage.content.map((doctor) => (
                                        <tr key={doctor.id}>
                                            <td data-label="Doctor" className="font-semibold">
                                                {doctor.displayName}
                                            </td>
                                            <td data-label="Specialisation">
                                                {doctor.specialisationName}
                                            </td>
                                            <td data-label="SLMC number">{doctor.slmcNumber}</td>
                                            <td data-label="Qualifications">
                                                {doctor.qualifications || "—"}
                                            </td>
                                            <td data-label="Fee">
                                                {formatFee(doctor.consultationFee)}
                                            </td>
                                            <td data-label="Status">
                                                <span
                                                    className={`booking-status ${
                                                        doctor.active
                                                            ? ""
                                                            : "!bg-slate-100 !text-slate-600"
                                                    }`}
                                                >
                                                    {doctor.active ? "ACTIVE" : "INACTIVE"}
                                                </span>
                                            </td>
                                            <td data-label="Actions">
                                                <div className="booking-actions">
                                                    <button
                                                        type="button"
                                                        className="booking-button"
                                                        onClick={() => openEditModal(doctor)}
                                                        disabled={statusUpdatingId === doctor.id}
                                                    >
                                                        Edit
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className={
                                                            doctor.active
                                                                ? "booking-button booking-button-danger"
                                                                : "booking-button booking-button-primary"
                                                        }
                                                        disabled={statusUpdatingId !== null}
                                                        onClick={() => void handleToggleStatus(doctor)}
                                                    >
                                                        {statusUpdatingId === doctor.id
                                                            ? "Saving..."
                                                            : doctor.active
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
                                {doctorsPage.totalElements} doctor{doctorsPage.totalElements === 1 ? "" : "s"}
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
                                    Page {doctorsPage.page + 1} of {totalPages}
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
                    aria-labelledby="doctor-modal-title"
                >
                    <div className="w-full max-w-xl rounded-xl border border-slate-200 bg-white p-6 shadow-xl">
                        <div className="mb-4 flex items-start justify-between gap-4">
                            <div>
                                <h3 id="doctor-modal-title" className="text-lg font-semibold text-slate-900">
                                    {editingDoctor
                                        ? `Edit ${editingDoctor.displayName}`
                                        : "Create Doctor Profile"}
                                </h3>
                                <p className="mt-1 text-sm text-slate-500">
                                    {editingDoctor
                                        ? "Update specialisation, SLMC credentials, fee, and status."
                                        : "Select an unlinked DOCTOR account created by Admin."}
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
                            {!editingDoctor && (
                                <div className="staff-create-field">
                                    <label htmlFor="doctor-user-select">Eligible DOCTOR user</label>
                                    <select
                                        id="doctor-user-select"
                                        value={formValues.userId}
                                        onChange={(event) => handleSelectEligibleUser(event.target.value)}
                                        aria-invalid={Boolean(fieldErrors.userId)}
                                        aria-describedby={fieldErrors.userId ? "doctor-user-error" : undefined}
                                        disabled={submitting || loadingEligible}
                                    >
                                        <option value="">
                                            {loadingEligible
                                                ? "Loading eligible DOCTOR accounts..."
                                                : "Select a DOCTOR account"}
                                        </option>
                                        {eligibleUsers.map((user) => (
                                            <option key={user.id} value={String(user.id)}>
                                                {user.displayName ? `${user.displayName} ` : ""}
                                                (User #{user.id} · {user.accountStatus})
                                            </option>
                                        ))}
                                    </select>
                                    {fieldErrors.userId && (
                                        <p id="doctor-user-error" className="staff-create-field-error">
                                            {fieldErrors.userId}
                                        </p>
                                    )}
                                </div>
                            )}

                            <div className="grid gap-4 sm:grid-cols-2">
                                <div className="staff-create-field">
                                    <label htmlFor="doctor-specialisation-select">Specialisation</label>
                                    <select
                                        id="doctor-specialisation-select"
                                        value={formValues.specialisationId}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                specialisationId: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({
                                                ...current,
                                                specialisationId: "",
                                            }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.specialisationId)}
                                        aria-describedby={
                                            fieldErrors.specialisationId
                                                ? "doctor-specialisation-error"
                                                : undefined
                                        }
                                        disabled={submitting}
                                    >
                                        <option value="">Select specialisation</option>
                                        {selectableSpecialisations.map((spec) => (
                                            <option key={spec.id} value={String(spec.id)}>
                                                {spec.name}
                                                {spec.active ? "" : " (Inactive)"}
                                            </option>
                                        ))}
                                    </select>
                                    {fieldErrors.specialisationId && (
                                        <p id="doctor-specialisation-error" className="staff-create-field-error">
                                            {fieldErrors.specialisationId}
                                        </p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="doctor-slmc-input">SLMC number</label>
                                    <input
                                        id="doctor-slmc-input"
                                        type="text"
                                        maxLength={80}
                                        value={formValues.slmcNumber}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                slmcNumber: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, slmcNumber: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.slmcNumber)}
                                        aria-describedby={
                                            fieldErrors.slmcNumber ? "doctor-slmc-error" : undefined
                                        }
                                        disabled={submitting}
                                    />
                                    {fieldErrors.slmcNumber && (
                                        <p id="doctor-slmc-error" className="staff-create-field-error">
                                            {fieldErrors.slmcNumber}
                                        </p>
                                    )}
                                </div>
                            </div>

                            <div className="grid gap-4 sm:grid-cols-2">
                                <div className="staff-create-field">
                                    <label htmlFor="doctor-display-name-input">Display name</label>
                                    <input
                                        id="doctor-display-name-input"
                                        type="text"
                                        maxLength={200}
                                        value={formValues.displayName}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                displayName: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({ ...current, displayName: "" }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.displayName)}
                                        aria-describedby={
                                            fieldErrors.displayName ? "doctor-display-name-error" : undefined
                                        }
                                        disabled={submitting}
                                    />
                                    {fieldErrors.displayName && (
                                        <p id="doctor-display-name-error" className="staff-create-field-error">
                                            {fieldErrors.displayName}
                                        </p>
                                    )}
                                </div>

                                <div className="staff-create-field">
                                    <label htmlFor="doctor-fee-input">Consultation fee (LKR)</label>
                                    <input
                                        id="doctor-fee-input"
                                        type="number"
                                        min="0"
                                        step="0.01"
                                        value={formValues.consultationFee}
                                        onChange={(event) => {
                                            setFormValues((current) => ({
                                                ...current,
                                                consultationFee: event.target.value,
                                            }));
                                            setFieldErrors((current) => ({
                                                ...current,
                                                consultationFee: "",
                                            }));
                                        }}
                                        aria-invalid={Boolean(fieldErrors.consultationFee)}
                                        aria-describedby={
                                            fieldErrors.consultationFee ? "doctor-fee-error" : undefined
                                        }
                                        disabled={submitting}
                                    />
                                    {fieldErrors.consultationFee && (
                                        <p id="doctor-fee-error" className="staff-create-field-error">
                                            {fieldErrors.consultationFee}
                                        </p>
                                    )}
                                </div>
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="doctor-qualifications-input">Qualifications</label>
                                <input
                                    id="doctor-qualifications-input"
                                    type="text"
                                    maxLength={2000}
                                    placeholder="e.g. MBBS, MD (Cardiology)"
                                    value={formValues.qualifications}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            qualifications: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({
                                            ...current,
                                            qualifications: "",
                                        }));
                                    }}
                                    aria-invalid={Boolean(fieldErrors.qualifications)}
                                    disabled={submitting}
                                />
                                {fieldErrors.qualifications && (
                                    <p className="staff-create-field-error">{fieldErrors.qualifications}</p>
                                )}
                            </div>

                            <div className="staff-create-field">
                                <label htmlFor="doctor-bio-input">Bio (optional)</label>
                                <textarea
                                    id="doctor-bio-input"
                                    rows={3}
                                    maxLength={4000}
                                    className="w-full rounded-lg border border-slate-200 p-3 text-sm"
                                    value={formValues.bio}
                                    onChange={(event) => {
                                        setFormValues((current) => ({
                                            ...current,
                                            bio: event.target.value,
                                        }));
                                        setFieldErrors((current) => ({ ...current, bio: "" }));
                                    }}
                                    disabled={submitting}
                                />
                                {fieldErrors.bio && (
                                    <p className="staff-create-field-error">{fieldErrors.bio}</p>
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
                                Active for session scheduling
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
                                        : editingDoctor
                                          ? "Save changes"
                                          : "Create profile"}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </>
    );
}
