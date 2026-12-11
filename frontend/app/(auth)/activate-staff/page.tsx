"use client";

import Link from "next/link";
import { useRef, useState } from "react";
import type { FormEvent } from "react";
import PasswordField from "@/components/auth/PasswordField";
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
                activationCode: values.activationCode.trim(),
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

    const hasLength = values.password.length >= 8;
    const hasLetter = /[A-Za-z]/.test(values.password);
    const hasDigit = /\d/.test(values.password);
    const hasSymbol = /[^A-Za-z0-9\s]/.test(values.password);

    return (
        <>
            <span className="auth-card-eyebrow">Staff Onboarding</span>
            <h2>Activate Staff Account</h2>
            <p className="auth-description">
                Enter your email and one-time activation code from the administrator, then set your password.
            </p>

            {success ? (
                <div className="auth-success" role="status">
                    Your staff account is now activated.{" "}
                    <Link href="/login">Sign in to continue.</Link>
                </div>
            ) : (
                <form className="auth-form" onSubmit={handleSubmit} noValidate>
                    <div className="auth-field">
                        <label htmlFor="activation-email">Staff Email Address</label>
                        <input
                            id="activation-email"
                            name="email"
                            type="email"
                            autoComplete="email"
                            placeholder="doctor@lankacare.lk"
                            maxLength={254}
                            required
                            value={values.email}
                            onChange={(event) => updateField("email", event.target.value)}
                            aria-invalid={Boolean(fieldErrors.email)}
                            aria-describedby={fieldErrors.email ? "activation-email-error" : undefined}
                            className={fieldErrors.email ? "input-invalid" : undefined}
                        />
                        {fieldErrors.email && (
                            <p id="activation-email-error" className="auth-field-error" role="alert">
                                {fieldErrors.email}
                            </p>
                        )}
                    </div>

                    <div className="auth-field">
                        <label htmlFor="activation-code">One-Time Activation Code</label>
                        <input
                            id="activation-code"
                            name="activationCode"
                            type="text"
                            autoComplete="one-time-code"
                            placeholder="Paste single-use activation code"
                            maxLength={43}
                            required
                            value={values.activationCode}
                            onChange={(event) => updateField("activationCode", event.target.value)}
                            aria-invalid={Boolean(fieldErrors.activationCode)}
                            aria-describedby={
                                fieldErrors.activationCode ? "activation-code-error" : undefined
                            }
                            className={
                                fieldErrors.activationCode
                                    ? "auth-code-input input-invalid"
                                    : "auth-code-input"
                            }
                        />
                        {fieldErrors.activationCode && (
                            <p id="activation-code-error" className="auth-field-error" role="alert">
                                {fieldErrors.activationCode}
                            </p>
                        )}
                    </div>

                    <div className="auth-row">
                        <PasswordField
                            id="activation-password"
                            name="password"
                            label="New Password"
                            autoComplete="new-password"
                            placeholder="Strong password"
                            maxLength={1024}
                            value={values.password}
                            onChange={(nextValue) => updateField("password", nextValue)}
                            error={fieldErrors.password}
                            errorId="activation-password-error"
                        />

                        <PasswordField
                            id="activation-confirm-password"
                            name="confirmPassword"
                            label="Confirm Password"
                            autoComplete="new-password"
                            placeholder="Re-enter password"
                            maxLength={1024}
                            value={values.confirmPassword}
                            onChange={(nextValue) => updateField("confirmPassword", nextValue)}
                            error={fieldErrors.confirmPassword}
                            errorId="activation-confirm-password-error"
                        />
                    </div>

                    <ul className="auth-policy-list" aria-label="Password strength checklist">
                        <li className={hasLength ? "met" : undefined}>8+ chars</li>
                        <li className={hasLetter ? "met" : undefined}>Letter</li>
                        <li className={hasDigit ? "met" : undefined}>Number</li>
                        <li className={hasSymbol ? "met" : undefined}>Symbol</li>
                    </ul>

                    {formError && <p className="auth-error" role="alert">{formError}</p>}

                    <div className="auth-form-actions">
                        <button
                            type="submit"
                            className="primary-button"
                            disabled={submitting}
                        >
                            {submitting ? "Activating Account..." : "Activate Account"}
                        </button>
                    </div>
                </form>
            )}

            {!success && (
                <div className="auth-footer-links">
                    <p className="auth-switch">
                        Already activated?{" "}
                        <Link href="/login">Sign in</Link>
                    </p>
                    <p className="auth-switch">
                        Are you a patient?{" "}
                        <Link href="/register">Create a patient account</Link>
                    </p>
                </div>
            )}
        </>
    );
}
