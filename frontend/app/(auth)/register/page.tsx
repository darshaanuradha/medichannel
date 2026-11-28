"use client";

import Link from "next/link";
import { useState } from "react";
import type { FormEvent } from "react";
import { submitAuthRequest } from "@/lib/auth-client";

export default function RegisterPage() {
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState("");
    const [success, setSuccess] = useState(false);
    const [submitting, setSubmitting] = useState(false);

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setError("");
        setSuccess(false);
        if (!meetsPasswordPolicy(password)) {
            setError("Password must contain at least 8 characters, a letter, a number, and a symbol.");
            return;
        }

        setSubmitting(true);
        try {
            await submitAuthRequest("register", { email, password });
            setPassword("");
            setSuccess(true);
        } catch (requestError) {
            setError(
                requestError instanceof Error
                    ? requestError.message
                    : "Unable to create the account. Please try again.",
            );
        } finally {
            setSubmitting(false);
        }
    }

    return (
        <>
            <h2>Create Account</h2>
            <p className="auth-description">
                Register to get started with MediChannel.
            </p>

            {success ? (
                <p className="auth-success" role="status">
                    Account created.{" "}
                    <Link href="/login">Sign in to continue.</Link>
                </p>
            ) : (
            <form className="auth-form" onSubmit={handleSubmit}>
                <label htmlFor="register-email">Email Address</label>
                <input
                    id="register-email"
                    name="email"
                    type="email"
                    autoComplete="email"
                    required
                    value={email}
                    onChange={(event) => setEmail(event.target.value)}
                />

                <label htmlFor="register-password">Password</label>
                <input
                    id="register-password"
                    name="password"
                    type="password"
                    autoComplete="new-password"
                    required
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                    aria-describedby="password-requirements"
                />
                <p id="password-requirements" className="auth-hint">
                    At least 8 characters, including a letter, a number, and a symbol.
                </p>

                {error && <p className="auth-error" role="alert">{error}</p>}

                <button
                    type="submit"
                    className="primary-button"
                    disabled={submitting}
                >
                    {submitting ? "Creating Account..." : "Create Account"}
                </button>
            </form>
            )}

            <p className="auth-switch">
                Already have an account?{" "}
                <Link href="/login">Sign In</Link>
            </p>
        </>
    );
}

function meetsPasswordPolicy(password: string): boolean {
    const codePoints = Array.from(password);
    return codePoints.length >= 8
        && /\p{L}/u.test(password)
        && /\p{N}/u.test(password)
        && /[^\p{L}\p{N}]/u.test(password);
}
