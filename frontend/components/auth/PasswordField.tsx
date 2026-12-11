"use client";

import { useState } from "react";

interface PasswordFieldProps {
    id: string;
    name: string;
    label: string;
    value: string;
    onChange: (value: string) => void;
    autoComplete: string;
    placeholder?: string;
    required?: boolean;
    maxLength?: number;
    error?: string;
    errorId?: string;
    hint?: string;
    hintId?: string;
    showPolicyChecklist?: boolean;
}

export default function PasswordField({
    id,
    name,
    label,
    value,
    onChange,
    autoComplete,
    placeholder,
    required = true,
    maxLength = 128,
    error,
    errorId,
    hint,
    hintId,
    showPolicyChecklist = false,
}: PasswordFieldProps) {
    const [visible, setVisible] = useState(false);

    const describedBy = [error ? errorId : null, hintId ?? null]
        .filter((part): part is string => Boolean(part))
        .join(" ") || undefined;

    const hasLength = value.length >= 8;
    const hasLetter = /[A-Za-z]/.test(value);
    const hasDigit = /\d/.test(value);
    const hasSymbol = /[^A-Za-z0-9\s]/.test(value);

    return (
        <div className="auth-field">
            <label htmlFor={id}>{label}</label>
            <div className="auth-password-wrap">
                <input
                    id={id}
                    name={name}
                    type={visible ? "text" : "password"}
                    autoComplete={autoComplete}
                    placeholder={placeholder}
                    required={required}
                    maxLength={maxLength}
                    value={value}
                    onChange={(event) => onChange(event.target.value)}
                    aria-invalid={Boolean(error)}
                    aria-describedby={describedBy}
                    className={error ? "input-invalid" : undefined}
                />
                <button
                    type="button"
                    className="auth-password-toggle"
                    onClick={() => setVisible((current) => !current)}
                    aria-label={visible ? `Hide ${label.toLowerCase()}` : `Show ${label.toLowerCase()}`}
                    aria-pressed={visible}
                    title={visible ? "Hide password" : "Show password"}
                >
                    {visible ? (
                        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                            <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94" />
                            <path d="M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19" />
                            <line x1="1" y1="1" x2="23" y2="23" />
                        </svg>
                    ) : (
                        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                            <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                            <circle cx="12" cy="12" r="3" />
                        </svg>
                    )}
                </button>
            </div>
            {hint && (
                <p id={hintId} className="auth-hint">
                    {hint}
                </p>
            )}
            {showPolicyChecklist && (
                <ul className="auth-policy-list" aria-label="Password strength checklist">
                    <li className={hasLength ? "met" : undefined}>8+ chars</li>
                    <li className={hasLetter ? "met" : undefined}>Letter</li>
                    <li className={hasDigit ? "met" : undefined}>Number</li>
                    <li className={hasSymbol ? "met" : undefined}>Symbol</li>
                </ul>
            )}
            {error && (
                <p id={errorId} className="auth-field-error" role="alert">
                    {error}
                </p>
            )}
        </div>
    );
}
