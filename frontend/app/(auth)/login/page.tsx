"use client";

import Link from "next/link";
import { useState } from "react";
import type { FormEvent } from "react";
import { useRouter } from "next/navigation";
import { submitAuthRequest } from "@/lib/auth-client";
import { roleHome } from "@/lib/auth-contract";

export default function LoginPage() {
    const router = useRouter();
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState("");
    const [submitting, setSubmitting] = useState(false);

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        setError("");
        setSubmitting(true);

        try {
            const user = await submitAuthRequest("login", { email, password });
            if (!user || !("role" in user)) {
                throw new Error("Unable to sign in. Please try again.");
            }
            router.replace(roleHome[user.role]);
            router.refresh();
        } catch (requestError) {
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
            <h2>Welcome Back</h2>
            <p className="auth-description">
                Sign in to your MediChannel account.
            </p>

            <form className="auth-form" onSubmit={handleSubmit}>
                <label htmlFor="login-email">Email Address</label>
                <input
                    id="login-email"
                    name="email"
                    type="email"
                    autoComplete="email"
                    required
                    value={email}
                    onChange={(event) => setEmail(event.target.value)}
                />

                <label htmlFor="login-password">Password</label>
                <input
                    id="login-password"
                    name="password"
                    type="password"
                    autoComplete="current-password"
                    required
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                />

                {error && <p className="auth-error" role="alert">{error}</p>}

                <button
                    type="submit"
                    className="primary-button"
                    disabled={submitting}
                >
                    {submitting ? "Signing In..." : "Sign In"}
                </button>
            </form>

            <p className="auth-switch">
                Don&apos;t have an account?{" "}
                <Link href="/register">Create Account</Link>
            </p>
            <p className="auth-switch">
                Staff member with an activation code?{" "}
                <Link href="/activate-staff">Activate Staff Account</Link>
            </p>
        </>
    );
}
