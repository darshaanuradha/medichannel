"use client";

import Link from "next/link";
import { useState } from "react";
import type { FormEvent } from "react";
import { useRouter } from "next/navigation";
import PasswordField from "@/components/auth/PasswordField";
import { AuthRequestError, submitAuthRequest } from "@/lib/auth-client";
import { PASSWORD_CHANGE_REQUIRED, roleHome } from "@/lib/auth-contract";
import FirstLoginPasswordForm from "./FirstLoginPasswordForm";

function resolveSafeCustomerNext(raw: string | null): string | null {
    if (!raw || !raw.startsWith("/patient/") || raw.startsWith("//")) {
        return null;
    }
    return raw;
}

export default function LoginPage() {
    const router = useRouter();
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [mustChangePassword, setMustChangePassword] = useState(false);
    const [notice, setNotice] = useState("");

    function leaveFirstLogin(message: string) {
        setMustChangePassword(false);
        setPassword("");
        setNotice(message);
    }

    if (mustChangePassword) {
        return (
            <FirstLoginPasswordForm
                email={email}
                temporaryPassword={password}
                onDone={leaveFirstLogin}
                onCancel={() => leaveFirstLogin("")}
            />
        );
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setError("");
        setSubmitting(true);
        setNotice("");

        try {
            const user = await submitAuthRequest("login", { email: email.trim(), password });
            if (!user || !("role" in user)) {
                throw new Error("Unable to sign in. Please try again.");
            }
            const nextTarget =
                user.role === "CUSTOMER" && typeof window !== "undefined"
                    ? resolveSafeCustomerNext(new URLSearchParams(window.location.search).get("next"))
                    : null;
            router.replace(nextTarget ?? roleHome[user.role]);
            router.refresh();
        } catch (requestError) {
            if (requestError instanceof AuthRequestError
                && requestError.code === PASSWORD_CHANGE_REQUIRED) {
                setMustChangePassword(true);
                return;
            }
            setError(
                requestError instanceof Error
                    ? requestError.message
                    : "Unable to sign in. Please try again.",
            );
        } finally {
            setSubmitting(false);
        }
    }

    return (
        <>
            <span className="auth-card-eyebrow">Account Sign In</span>
            <h2>Welcome Back</h2>
            <p className="auth-description">
                Sign in to your MediChannel patient, doctor, manager, or administrator account.
            </p>

            <form className="auth-form" onSubmit={handleSubmit}>
                <div className="auth-field">
                    <label htmlFor="login-email">Email Address</label>
                    <input
                        id="login-email"
                        name="email"
                        type="email"
                        autoComplete="email"
                        placeholder="you@example.com"
                        required
                        value={email}
                        onChange={(event) => setEmail(event.target.value)}
                    />
                </div>

                <PasswordField
                    id="login-password"
                    name="password"
                    label="Password"
                    autoComplete="current-password"
                    placeholder="Enter your password"
                    value={password}
                    onChange={setPassword}
                />

                {notice && <p className="auth-notice" role="status">{notice}</p>}
                {error && <p className="auth-error" role="alert">{error}</p>}

                <div className="auth-form-actions">
                    <button
                        type="submit"
                        className="primary-button"
                        disabled={submitting}
                    >
                        {submitting ? "Signing In..." : "Sign In"}
                    </button>
                </div>
            </form>

            <div className="auth-footer-links">
                <p className="auth-switch">
                    Don&apos;t have an account?{" "}
                    <Link href="/register">Create Account</Link>
                </p>
                <p className="auth-switch">
                    Staff member with an activation code?{" "}
                    <Link href="/activate-staff">Activate Staff Account</Link>
                </p>
            </div>
        </>
    );
}
