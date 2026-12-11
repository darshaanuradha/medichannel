"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

import { navigationConfig } from "@/constants/navigation";
import type { UserRole } from "@/constants/navigation";
import type { CurrentUser } from "@/lib/auth-contract";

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

    return (
        <aside className={`sidebar ${mobileOpen ? "sidebar-open" : ""}`}>
            <Link href="/" className="sidebar-brand" onClick={onClose}>
                <div className="mc-brand-mark mc-brand-mark-light" aria-hidden="true">
                    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="square">
                        <path d="M12 4v16" />
                        <path d="M4 12h16" />
                    </svg>
                </div>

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
                                {item.icon}
                            </span>
                            <span>{item.label}</span>
                        </Link>
                    );
                })}
            </nav>

            <div className="sidebar-bottom">
                <div className="sidebar-user">
                    <div className="user-avatar" aria-hidden="true">
                        {user.role.slice(0, 2)}
                    </div>

                    <div>
                        <strong>Account #{user.userId}</strong>
                        <span>{user.role}</span>
                    </div>
                </div>
            </div>
        </aside>
    );
}
