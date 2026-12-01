"use client";

import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { ApiError, apiPost } from "@/lib/api";
import { isCreatedStaffAccountResponse } from "@/lib/staff-contract-validation";
import type {
    CreateStaffAccountRequest,
    CreatedStaffAccountResponse,
    StaffRole,
} from "@/lib/staff-contract";
import {
    removeInvalidatedCreatedResponse,
    visibleCreatedActivationCode,
} from "@/components/admin/staff-code-lifecycle";

export interface StaffCreateValues {
    displayName: string;
    email: string;
    role: StaffRole;
}

export type StaffCreateFieldErrors = Partial<Record<keyof StaffCreateValues, string>>;

export function validateStaffCreateValues(
    values: StaffCreateValues,
): StaffCreateFieldErrors {
    const errors: StaffCreateFieldErrors = {};
    const displayName = values.displayName.trim();
    const email = values.email.trim();

    if (!displayName) {
        errors.displayName = "Display name is required.";
    } else if (displayName.length > 200) {
        errors.displayName = "Display name must be at most 200 characters.";
    }

    if (!email) {
        errors.email = "Email address is required.";
    } else if (email.length > 254) {
        errors.email = "Email address must be at most 254 characters.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        errors.email = "Enter a valid email address.";
    }

    if (values.role !== "DOCTOR" && values.role !== "MANAGER") {
        errors.role = "Select DOCTOR or MANAGER.";
    }

    return errors;
}

export function canSubmitStaffCreate(submitting: boolean): boolean {
    return !submitting;
}

export function staffCreateErrorMessage(error: unknown): {
    message: string;
    unauthorized: boolean;
} {
    if (error instanceof ApiError) {
        switch (error.status) {
            case 400:
                return {
                    message: "The staff account details are invalid. Review the form and try again.",
                    unauthorized: false,
                };
            case 401:
                return {
                    message: "Your session has expired. Sign in again.",
                    unauthorized: true,
                };
            case 403:
                return {
                    message: "You do not have permission to create staff accounts.",
                    unauthorized: false,
                };
            case 409:
                return {
                    message: "A staff account with this email already exists.",
                    unauthorized: false,
                };
            case 429:
                return {
                    message: error.retryAfter
                        ? `Too many requests. Try again in ${error.retryAfter} seconds.`
                        : "Too many requests. Please wait before trying again.",
                    unauthorized: false,
                };
            case 503:
                return {
                    message: "The staff account service is temporarily unavailable. Please try again.",
                    unauthorized: false,
                };
            case 502:
                return {
                    message: "The server returned an invalid response. Check the staff list before retrying.",
                    unauthorized: false,
                };
            default:
                return {
                    message: "The staff account could not be created. Please try again.",
                    unauthorized: false,
                };
        }
    }

    return {
        message: "A network error occurred. Check the connection and try again.",
        unauthorized: false,
    };
}

export async function createStaffAccount(
    request: CreateStaffAccountRequest,
): Promise<CreatedStaffAccountResponse> {
    let response: unknown;
    try {
        response = await apiPost<unknown>("/admin/staff-accounts", request);
    } catch (error) {
        if (error instanceof ApiError && error.status >= 200 && error.status < 300) {
            throw new ApiError(502, "Invalid staff creation response");
        }
        throw error;
    }
    if (!isCreatedStaffAccountResponse(response)) {
        throw new ApiError(502, "Invalid staff creation response");
    }
    return response;
}

export async function copyActivationCode(
    code: string,
    clipboard: Pick<Clipboard, "writeText"> | undefined,
): Promise<boolean> {
    if (!clipboard) {
        return false;
    }
    try {
        await clipboard.writeText(code);
        return true;
    } catch {
        return false;
    }
}

export function formatActivationExpiry(expiresAt: string): string {
    const date = new Date(expiresAt);
    if (Number.isNaN(date.getTime())) {
        return "Expiry time unavailable";
    }
    return date.toLocaleString();
}

export default function StaffCreateForm({
    onCreated,
    onCodeDismissed,
    onUnauthorized,
    invalidatedCodeAccountId = null,
}: {
    onCreated?: (accountId: number) => void;
    onCodeDismissed?: (accountId: number) => void;
    onUnauthorized?: () => void;
    invalidatedCodeAccountId?: number | null;
}) {
    const router = useRouter();
    const [values, setValues] = useState<StaffCreateValues>({
        displayName: "",
        email: "",
        role: "DOCTOR",
    });
    const [fieldErrors, setFieldErrors] = useState<StaffCreateFieldErrors>({});
    const [formError, setFormError] = useState("");
    const [successMessage, setSuccessMessage] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [created, setCreated] = useState<CreatedStaffAccountResponse | null>(null);
    const [copyMessage, setCopyMessage] = useState("");
    const [observedInvalidatedCodeAccountId, setObservedInvalidatedCodeAccountId] = useState(
        invalidatedCodeAccountId,
    );

    // Apply the parent invalidation before this render can expose the matching response.
    if (observedInvalidatedCodeAccountId !== invalidatedCodeAccountId) {
        setObservedInvalidatedCodeAccountId(invalidatedCodeAccountId);
        if (created?.id === invalidatedCodeAccountId) {
            setCreated(removeInvalidatedCreatedResponse(
                created,
                invalidatedCodeAccountId,
            ));
            setCopyMessage("");
        }
    }

    function updateValue(field: keyof StaffCreateValues, value: string) {
        setValues((current) => ({
            ...current,
            [field]: field === "role"
                ? (value as StaffRole)
                : value,
        }));
        setFieldErrors((current) => ({
            ...current,
            [field]: undefined,
        }));
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (!canSubmitStaffCreate(submitting)) {
            return;
        }

        setFormError("");
        setSuccessMessage("");
        setCopyMessage("");

        const errors = validateStaffCreateValues(values);
        setFieldErrors(errors);
        if (Object.keys(errors).length > 0) {
            return;
        }

        setSubmitting(true);
        const previousAccountId = created?.id;
        setCreated(null);
        if (previousAccountId !== undefined) {
            onCodeDismissed?.(previousAccountId);
        }

        const request: CreateStaffAccountRequest = {
            displayName: values.displayName.trim(),
            email: values.email.trim(),
            role: values.role,
        };

        try {
            const response = await createStaffAccount(request);
            setCreated(response);
            onCreated?.(response.id);
            setValues({
                displayName: "",
                email: "",
                role: "DOCTOR",
            });
            setFieldErrors({});
            setSuccessMessage("Staff account created. The activation code is shown below.");
        } catch (error) {
            const handled = staffCreateErrorMessage(error);
            setCreated(null);
            if (handled.unauthorized) {
                onUnauthorized?.();
                router.replace("/login");
                router.refresh();
            } else {
                setFormError(handled.message);
            }
        } finally {
            setSubmitting(false);
        }
    }

    async function handleCopy() {
        const visibleCode = visibleCreatedActivationCode(created, invalidatedCodeAccountId);
        if (!visibleCode) {
            return;
        }
        const copied = await copyActivationCode(
            visibleCode.activationCode,
            typeof navigator !== "undefined" ? navigator.clipboard : undefined,
        );
        setCopyMessage(
            copied
                ? "Activation code copied."
                : "Clipboard access failed. The code remains visible for manual copying.",
        );
    }

    function dismissCode() {
        const accountId = created?.id;
        setCreated(null);
        setCopyMessage("");
        if (accountId !== undefined) {
            onCodeDismissed?.(accountId);
        }
    }

    const displayedCode = visibleCreatedActivationCode(created, invalidatedCodeAccountId);
    const displayedSuccessMessage = created?.id === invalidatedCodeAccountId
        ? ""
        : successMessage;

    return (
        <section className="staff-create-section">
            <div className="staff-create-header">
                <h3>Create staff account</h3>
                <p>Create a DOCTOR or MANAGER account and issue an activation code.</p>
            </div>

            {formError && (
                <p className="staff-create-alert staff-create-alert-error" role="alert">
                    {formError}
                </p>
            )}
            {displayedSuccessMessage && (
                <p className="staff-create-alert staff-create-alert-success" role="status">
                    {displayedSuccessMessage}
                </p>
            )}

            <form className="staff-create-form" onSubmit={handleSubmit} noValidate>
                <div className="staff-create-field">
                    <label htmlFor="staff-display-name">Display name</label>
                    <input
                        id="staff-display-name"
                        name="displayName"
                        type="text"
                        maxLength={200}
                        value={values.displayName}
                        onChange={(event) => updateValue("displayName", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.displayName)}
                        aria-describedby={fieldErrors.displayName ? "staff-display-name-error" : undefined}
                        disabled={submitting}
                        autoComplete="name"
                    />
                    {fieldErrors.displayName && (
                        <p id="staff-display-name-error" className="staff-create-field-error">
                            {fieldErrors.displayName}
                        </p>
                    )}
                </div>

                <div className="staff-create-field">
                    <label htmlFor="staff-email">Email</label>
                    <input
                        id="staff-email"
                        name="email"
                        type="email"
                        maxLength={254}
                        value={values.email}
                        onChange={(event) => updateValue("email", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.email)}
                        aria-describedby={fieldErrors.email ? "staff-email-error" : undefined}
                        disabled={submitting}
                        autoComplete="email"
                    />
                    {fieldErrors.email && (
                        <p id="staff-email-error" className="staff-create-field-error">
                            {fieldErrors.email}
                        </p>
                    )}
                </div>

                <div className="staff-create-field">
                    <label htmlFor="staff-role">Role</label>
                    <select
                        id="staff-role"
                        name="role"
                        value={values.role}
                        onChange={(event) => updateValue("role", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.role)}
                        aria-describedby={fieldErrors.role ? "staff-role-error" : undefined}
                        disabled={submitting}
                    >
                        <option value="DOCTOR">DOCTOR</option>
                        <option value="MANAGER">MANAGER</option>
                    </select>
                    {fieldErrors.role && (
                        <p id="staff-role-error" className="staff-create-field-error">
                            {fieldErrors.role}
                        </p>
                    )}
                </div>

                <button
                    type="submit"
                    className="primary-button"
                    disabled={submitting}
                >
                    {submitting ? "Creating..." : "Create staff account"}
                </button>
            </form>

            {displayedCode && (
                <div
                    className="staff-code-panel"
                    role="region"
                    aria-labelledby="staff-code-title"
                    aria-live="polite"
                >
                    <h4 id="staff-code-title">Staff activation code</h4>
                    <p>
                        This code is displayed only once. Transfer it securely to the staff member.
                    </p>
                    <p><strong>Expires:</strong> {formatActivationExpiry(displayedCode.expiresAt)}</p>
                    <code className="staff-code-value">{displayedCode.activationCode}</code>
                    <div className="staff-code-actions">
                        <button type="button" className="secondary-button" onClick={() => void handleCopy()}>
                            Copy
                        </button>
                        <button type="button" className="secondary-button" onClick={dismissCode}>
                            Dismiss
                        </button>
                    </div>
                    {copyMessage && (
                        <p className="staff-create-hint" role="status">{copyMessage}</p>
                    )}
                </div>
            )}
        </section>
    );
}
