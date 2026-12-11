"use client";

import { useState } from "react";
import type { ReactNode } from "react";

import Sidebar from "@/components/navigation/Sidebar";
import Header from "@/components/navigation/Header";
import Footer from "@/components/navigation/Footer";

import type { CurrentUser } from "@/lib/auth-contract";
import type { UserRole } from "@/constants/navigation";

interface DashboardLayoutProps {
    children: ReactNode;
    role: UserRole;
    title: string;
    user: CurrentUser;
}

export default function DashboardLayout({
    children,
    role,
    title,
    user,
}: DashboardLayoutProps) {

    const [mobileOpen, setMobileOpen] = useState(false);

    return (
        <div className="dashboard-layout">

            <Sidebar
                role={role}
                user={user}
                mobileOpen={mobileOpen}
                onClose={() => setMobileOpen(false)}
            />

            {mobileOpen && (
                <div
                    className="sidebar-overlay"
                    onClick={() => setMobileOpen(false)}
                />
            )}

            <div className="dashboard-main">

                <Header
                    role={role}
                    title={title}
                    user={user}
                    onMenuClick={() => setMobileOpen(!mobileOpen)}
                />

                <main className="dashboard-content">
                    {children}
                </main>

                <Footer />

            </div>

        </div>
    );
}