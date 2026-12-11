"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

import AppIcon, { BrandMark } from "@/components/common/AppIcon";
import { navigationConfig } from "@/constants/navigation";
import type { UserRole } from "@/constants/navigation";
import {
    getUserDisplayName,
    getUserInitials,
    roleProfile,
    type CurrentUser,
} from "@/lib/auth-contract";

interface SidebarProps {
    role: UserRole;
    user: CurrentUser;
    mobileOpen: boolean;
    onClose: () => void;
}

const roleNames: Record<UserRole, string> = {
    patient: "Patient Portal",
    doctor: "Doctor Portal",
    staff: "Clinic Operations",
    admin: "Administration",
};

export default function Sidebar({
    role,
    user,
    mobileOpen,
    onClose,
}: SidebarProps) {
    const pathname = usePathname();
    const displayName = getUserDisplayName(user);
    const profileHref = roleProfile[user.role];

    return (
        <aside className={`sidebar ${mobileOpen ? "sidebar-open" : ""}`}>
            <Link href="/" className="sidebar-brand" onClick={onClose}>
                <BrandMark light size="sm" />

                <div>
                    <h2>MediChannel</h2>
                    <span>Lanka Care Hospital</span>
                </div>
            </Link>

            <div className="sidebar-role">{roleNames[role]}</div>

            <nav className="sidebar-navigation" aria-label="Portal navigation">
                {navigationConfig[role].map((item) => {
                    const isActive =
                        pathname === item.href || pathname.startsWith(`${item.href}/`);

                    return (
                        <Link
                            key={item.href}
                            href={item.href}
                            onClick={onClose}
                            aria-current={isActive ? "page" : undefined}
                            className={`nav-item ${isActive ? "active" : ""}`}
                        >
                            <span className="nav-icon" aria-hidden="true">
                                <AppIcon name={item.icon} size={17} />
                            </span>
                            <span>{item.label}</span>
                        </Link>
                    );
                })}
            </nav>

            <div className="sidebar-bottom">
                <Link
                    href={profileHref}
                    onClick={onClose}
                    className="sidebar-user sidebar-user-link"
                    aria-label={displayName ? `${displayName} profile` : `${user.role} profile`}
                >
                    <div className="user-avatar" aria-hidden="true">
                        {displayName ? (
                            getUserInitials(displayName)
                        ) : (
                            <AppIcon name="profile" size={17} />
                        )}
                    </div>

                    <div className="sidebar-user-meta">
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
            </div>
        </aside>
    );
}
