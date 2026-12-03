"use client";

import Link from "next/link";
import { useRef, useState } from "react";
import type { FormEvent } from "react";
import { ApiError, apiPost } from "@/lib/api";
import { meetsPasswordPolicy } from "@/lib/password-validation";

export interface StaffActivationValues {
    email: string;
    activationCode: string;
    password: string;
    confirmPassword: string;
}

export interface StaffActivationRequest {
    email: string;
    activationCode: string;
    password: string;
}

export type StaffActivationFieldErrors =
    Partial<Record<keyof StaffActivationValues, string>>;

export function validateStaffActivationValues(
    values: StaffActivationValues,
): StaffActivationFieldErrors {
    const errors: StaffActivationFieldErrors = {};
    const email = values.email.trim();

    if (!email) {
        errors.email = "Email address is required.";
    } else if (email.length > 254) {
        errors.email = "Email address must be at most 254 characters.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        errors.email = "Enter a valid email address.";
    }

    if (!values.activationCode.trim()) {
        errors.activationCode = "Activation code is required.";
    } else if (values.activationCode.length > 43) {
        errors.activationCode = "Activation code must be at most 43 characters.";
    }

    if (!values.password) {
        errors.password = "Password is required.";
    } else if (values.password.length > 1024) {
        errors.password = "Password must be at most 1024 characters.";
    } else if (!meetsPasswordPolicy(values.password)) {
        errors.password =
            "Password must contain at least 8 characters, a letter, a number, and a symbol.";
    }

    if (!values.confirmPassword) {
        errors.confirmPassword = "Confirm your password.";
    } else if (values.password !== values.confirmPassword) {
        errors.confirmPassword = "Passwords do not match.";
    }

    return errors;
}

export function beginStaffActivationSubmission(lock: { current: boolean }): boolean {
    if (lock.current) {
        return false;
    }
    lock.current = true;
    return true;
}

export function endStaffActivationSubmission(lock: { current: boolean }): void {
    lock.current = false;
}

export async function activateStaffAccount(
    request: StaffActivationRequest,
): Promise<void> {
    await apiPost<void>("/auth/activate-staff", {
        email: request.email,
        activationCode: request.activationCode,
        password: request.password,
    });
}

export function staffActivationErrorMessage(error: unknown): string {
    if (error instanceof ApiError) {
        return error.message;
    }
    if (
        error instanceof Error
        && error.message === "Unable to start a secure request. Please try again."
    ) {
        return error.message;
    }
    return "A network error occurred. Check the connection and try again.";
}

export default function ActivateStaffPage() {
    const submissionLock = useRef(false);
    const [values, setValues] = useState<StaffActivationValues>({
        email: "",
        activationCode: "",
        password: "",
        confirmPassword: "",
    });
    const [fieldErrors, setFieldErrors] = useState<StaffActivationFieldErrors>({});
    const [formError, setFormError] = useState("");
    const [success, setSuccess] = useState(false);
    const [submitting, setSubmitting] = useState(false);

    function updateField(field: keyof StaffActivationValues, value: string) {
        setValues((current) => ({ ...current, [field]: value }));
        setFieldErrors((current) => ({ ...current, [field]: undefined }));
        setFormError("");
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setFormError("");

        const errors = validateStaffActivationValues(values);
        setFieldErrors(errors);
        if (Object.keys(errors).length > 0) {
            return;
        }
        if (!beginStaffActivationSubmission(submissionLock)) {
            return;
        }

        setSubmitting(true);
        try {
            await activateStaffAccount({
                email: values.email.trim(),
                activationCode: values.activationCode,
                password: values.password,
            });
            setValues({
                email: "",
                activationCode: "",
                password: "",
                confirmPassword: "",
            });
            setFieldErrors({});
            setSuccess(true);
        } catch (error) {
            setFormError(staffActivationErrorMessage(error));
        } finally {
            endStaffActivationSubmission(submissionLock);
            setSubmitting(false);
        }
    }

    return (
        <>
            <h2>Activate Staff Account</h2>
            <p className="auth-description">
                Enter the email address and one-time activation code provided by your administrator.
            </p>

            {success ? (
                <p className="auth-success" role="status">
                    Your account is activated.{" "}
                    <Link href="/login">Sign in</Link>
                </p>
            ) : (
                <form className="auth-form" onSubmit={handleSubmit} noValidate>
                    <label htmlFor="activation-email">Email Address</label>
                    <input
                        id="activation-email"
                        name="email"
                        type="email"
                        autoComplete="email"
                        maxLength={254}
                        required
                        value={values.email}
                        onChange={(event) => updateField("email", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.email)}
                        aria-describedby={fieldErrors.email ? "activation-email-error" : undefined}
                    />
                    {fieldErrors.email && (
                        <p id="activation-email-error" className="auth-error">
                            {fieldErrors.email}
                        </p>
                    )}

                    <label htmlFor="activation-code">One-time Activation Code</label>
                    <input
                        id="activation-code"
                        name="activationCode"
                        type="text"
                        autoComplete="one-time-code"
                        maxLength={43}
                        required
                        value={values.activationCode}
                        onChange={(event) => updateField("activationCode", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.activationCode)}
                        aria-describedby={
                            fieldErrors.activationCode ? "activation-code-error" : undefined
                        }
                    />
                    {fieldErrors.activationCode && (
                        <p id="activation-code-error" className="auth-error">
                            {fieldErrors.activationCode}
                        </p>
                    )}

                    <label htmlFor="activation-password">Password</label>
                    <input
                        id="activation-password"
                        name="password"
                        type="password"
                        autoComplete="new-password"
                        maxLength={1024}
                        required
                        value={values.password}
                        onChange={(event) => updateField("password", event.target.value)}
                        aria-invalid={Boolean(fieldErrors.password)}
                        aria-describedby={
                            fieldErrors.password
                                ? "activation-password-error"
                                : "activation-password-hint"
                        }
                    />
                    <p id="activation-password-hint" className="auth-hint">
                        At least 8 characters, including a letter, a number, and a symbol.
                    </p>
                    {fieldErrors.password && (
                        <p id="activation-password-error" className="auth-error">
                            {fieldErrors.password}
                        </p>
                    )}

                    <label htmlFor="activation-confirm-password">Confirm Password</label>
                    <input
                        id="activation-confirm-password"
                        name="confirmPassword"
                        type="password"
                        autoComplete="new-password"
                        maxLength={1024}
                        required
                        value={values.confirmPassword}
                        onChange={(event) =>
                            updateField("confirmPassword", event.target.value)
                        }
                        aria-invalid={Boolean(fieldErrors.confirmPassword)}
                        aria-describedby={
                            fieldErrors.confirmPassword
                                ? "activation-confirm-password-error"
                                : undefined
                        }
                    />
                    {fieldErrors.confirmPassword && (
                        <p id="activation-confirm-password-error" className="auth-error">
                            {fieldErrors.confirmPassword}
                        </p>
                    )}

                    {formError && <p className="auth-error" role="alert">{formError}</p>}

                    <button
                        type="submit"
                        className="primary-button"
                        disabled={submitting}
                    >
                        {submitting ? "Activating Account..." : "Activate Account"}
                    </button>
                </form>
            )}

            {!success && (
                <p className="auth-switch">
                    Already activated?{" "}
                    <Link href="/login">Sign in</Link>
                </p>
            )}
        </>
    );
}
