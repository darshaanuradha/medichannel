"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import type { CurrentUser } from "@/lib/auth-contract";
import { submitAuthRequest } from "@/lib/auth-client";

interface HeaderProps {
    title: string;
    onMenuClick: () => void;
    user: CurrentUser;
}

export default function Header({
    title,
    onMenuClick,
    user,
}: HeaderProps) {
    const router = useRouter();
    const [signingOut, setSigningOut] = useState(false);
    const [error, setError] = useState("");

    async function handleLogout() {
        setError("");
        setSigningOut(true);
        try {
            await submitAuthRequest("logout");
            router.replace("/login");
            router.refresh();
        } catch (logoutError) {
            setError(
                logoutError instanceof Error
                    ? logoutError.message
                    : "Unable to sign out. Please try again.",
            );
        } finally {
            setSigningOut(false);
        }
    }

    return (
        <header className="topbar">

            <div className="topbar-title">

                <button
                    className="mobile-menu-button"
                    onClick={onMenuClick}
                    aria-label="Toggle navigation"
                >
                    ☰
                </button>

                <h1>{title}</h1>

            </div>

            <div className="topbar-actions">

                <button
                    className="notification-button"
                    aria-label="Notifications"
                >
                    <svg
                        aria-hidden="true"
                        viewBox="0 0 24 24"
                        width="20"
                        height="20"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="1.8"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                    >
                        <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9" />
                        <path d="M10 21h4" />
                    </svg>
                    <span className="notification-dot"></span>
                </button>

                <div className="topbar-profile">

                    <div className="user-avatar">U</div>

                    <div>
                        <strong>User {user.userId}</strong>
                        <span>{user.role}</span>
                    </div>

                </div>

                <button
                    type="button"
                    className="secondary-button"
                    onClick={() => void handleLogout()}
                    disabled={signingOut}
                >
                    {signingOut ? "Signing out..." : "Sign out"}
                </button>

            </div>
            {error && <span className="auth-error" role="alert">{error}</span>}

        </header>
    );
}