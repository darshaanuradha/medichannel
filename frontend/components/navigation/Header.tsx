"use client";

import Link from "next/link";
import { useState } from "react";
import { useRouter } from "next/navigation";
import AppIcon from "@/components/common/AppIcon";
import NotificationBell from "@/components/NotificationBell";
import {
    getUserDisplayName,
    getUserInitials,
    roleProfile,
    type CurrentUser,
} from "@/lib/auth-contract";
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
    const displayName = getUserDisplayName(user);
    const profileHref = roleProfile[user.role];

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
                    <AppIcon name="menu" size={16} />
                    <span>Menu</span>
                </button>

                <h1>{title}</h1>

            </div>

            <div className="topbar-actions">

                <NotificationBell userId={user.userId} />

                <Link
                    href={profileHref}
                    className="topbar-profile topbar-profile-link"
                    aria-label={displayName ? `${displayName} profile` : `${user.role} profile`}
                >

                    <div className="user-avatar" aria-hidden="true">
                        {displayName ? (
                            getUserInitials(displayName)
                        ) : (
                            <AppIcon name="profile" size={17} />
                        )}
                    </div>

                    <div className="topbar-profile-meta">
                        {displayName ? (
                            <>
                                <strong>{displayName}</strong>
                                <span>{user.role}</span>
                            </>
                        ) : (
                            <strong>{user.role}</strong>
                        )}
                    </div>

                </Link>

                <button
                    type="button"
                    className="secondary-button topbar-logout-button"
                    onClick={() => void handleLogout()}
                    disabled={signingOut}
                >
                    <AppIcon name="logout" size={15} />
                    <span>{signingOut ? "Signing out..." : "Sign out"}</span>
                </button>

            </div>
            {error && <span className="auth-error" role="alert">{error}</span>}

        </header>
    );
}