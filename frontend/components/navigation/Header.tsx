"use client";

import Link from "next/link";
import { useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import AppIcon, { type IconName } from "@/components/common/AppIcon";
import NotificationBell from "@/components/NotificationBell";
import { navigationConfig, type UserRole } from "@/constants/navigation";
import {
    getUserDisplayName,
    getUserInitials,
    rolePage,
    roleProfile,
    type CurrentUser,
} from "@/lib/auth-contract";
import { submitAuthRequest } from "@/lib/auth-client";

interface HeaderProps {
    title: string;
    onMenuClick: () => void;
    user: CurrentUser;
    role?: UserRole;
}

const portalMeta: Record<
    UserRole,
    { kicker: string; icon: IconName; badgeClass: string }
> = {
    admin: {
        kicker: "MediChannel · System Governance",
        icon: "shield-check",
        badgeClass: "topbar-badge-admin",
    },
    doctor: {
        kicker: "MediChannel · Clinical Workspace",
        icon: "stethoscope",
        badgeClass: "topbar-badge-doctor",
    },
    staff: {
        kicker: "MediChannel · Clinic Operations",
        icon: "building",
        badgeClass: "topbar-badge-staff",
    },
    patient: {
        kicker: "MediChannel · Patient Care",
        icon: "heart-pulse",
        badgeClass: "topbar-badge-patient",
    },
};

function resolveCurrentSection(
    pathname: string | null,
    role: UserRole,
    profileHref: string,
    title: string,
): string | null {
    if (!pathname) {
        return null;
    }

    const navMatch = navigationConfig[role].find(
        (item) => pathname === item.href || pathname.startsWith(`${item.href}/`),
    );
    const label = navMatch
        ? navMatch.label
        : pathname === profileHref || pathname.startsWith(`${profileHref}/`)
            ? "My Profile"
            : null;

    if (!label || label.trim().toLowerCase() === title.trim().toLowerCase()) {
        return null;
    }
    return label;
}

export default function Header({
    title,
    onMenuClick,
    user,
    role,
}: HeaderProps) {
    const router = useRouter();
    const pathname = usePathname();
    const [signingOut, setSigningOut] = useState(false);
    const [error, setError] = useState("");
    const displayName = getUserDisplayName(user);
    const profileHref = roleProfile[user.role];
    const resolvedRole = role ?? rolePage[user.role];
    const meta = portalMeta[resolvedRole];
    const currentSection = resolveCurrentSection(
        pathname,
        resolvedRole,
        profileHref,
        title,
    );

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
                    type="button"
                    className="mobile-menu-button"
                    onClick={onMenuClick}
                    aria-label="Toggle navigation"
                >
                    <AppIcon name="menu" size={17} />
                    <span>Menu</span>
                </button>

                <div className="topbar-identity">
                    <span
                        className={`topbar-portal-badge ${meta.badgeClass}`}
                        aria-hidden="true"
                    >
                        <AppIcon name={meta.icon} size={18} />
                    </span>

                    <div className="topbar-heading-group">
                        <span className="topbar-kicker">{meta.kicker}</span>
                        <div className="topbar-title-row">
                            <h1>{title}</h1>
                            {currentSection && (
                                <span
                                    className="topbar-breadcrumb"
                                    aria-label={`Current section: ${currentSection}`}
                                >
                                    <AppIcon
                                        name="chevron-right"
                                        size={14}
                                        className="topbar-breadcrumb-sep"
                                    />
                                    <span className="topbar-section-pill">
                                        {currentSection}
                                    </span>
                                </span>
                            )}
                        </div>
                    </div>
                </div>

            </div>

            <div className="topbar-actions">

                <NotificationBell userId={user.userId} />

                <span className="topbar-divider" aria-hidden="true" />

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
                    aria-label={signingOut ? "Signing out" : "Sign out"}
                    onClick={() => void handleLogout()}
                    disabled={signingOut}
                >
                    <AppIcon name="logout" size={15} />
                    <span>{signingOut ? "Signing out..." : "Sign out"}</span>
                </button>

            </div>
            {error && (
                <span className="auth-error topbar-error-banner" role="alert">
                    {error}
                </span>
            )}

        </header>
    );
}