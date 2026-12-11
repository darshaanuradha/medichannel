import Link from "next/link";
import { redirect } from "next/navigation";
import { Suspense } from "react";
import AppIcon, { BrandMark } from "@/components/common/AppIcon";
import { roleHome } from "@/lib/auth-contract";
import { getCurrentUser } from "@/lib/server-auth";
import type { ReactNode } from "react";

export default function AuthLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <div className="auth-container">
            <aside className="auth-sidebar-panel" aria-label="MediChannel account access">
                <div className="auth-sidebar-top">
                    <Link href="/" className="auth-brand-inline">
                        <BrandMark light />
                        <span className="auth-brand-text">
                            <strong>MediChannel</strong>
                            <small>Lanka Care Hospital</small>
                        </span>
                    </Link>

                    <Link href="/" className="auth-home-link">
                        <AppIcon name="arrow-left" size={14} />
                        <span>Back to directory</span>
                    </Link>
                </div>

                <div className="auth-intro-body">
                    <span className="auth-intro-eyebrow">Hospital Account Access</span>
                    <h1>Care starts with a clear booking.</h1>
                    <p>
                        Sign in to reserve specialist appointment numbers, track your live clinic
                        queue, join online consultations, and review visit summaries in one secure
                        place.
                    </p>

                    <ul className="auth-highlights" aria-label="Platform highlights">
                        <li>
                            <span className="auth-highlight-icon" aria-hidden="true">
                                <AppIcon name="clock" size={15} />
                            </span>
                            <span>Live queue numbers and instant clinic updates</span>
                        </li>
                        <li>
                            <span className="auth-highlight-icon" aria-hidden="true">
                                <AppIcon name="shield-check" size={15} />
                            </span>
                            <span>AES-256 encrypted patient and clinical records</span>
                        </li>
                        <li>
                            <span className="auth-highlight-icon" aria-hidden="true">
                                <AppIcon name="chat" size={15} />
                            </span>
                            <span>Private doctor–patient online consultation chat</span>
                        </li>
                    </ul>
                </div>

                <div className="auth-sidebar-foot">
                    © 2026 MediChannel · Lanka Care Hospital, Colombo
                </div>
            </aside>

            <main className="auth-main-panel">
                <div className="auth-card">
                    <Suspense fallback={<p className="auth-loading" role="status">Loading account access...</p>}>
                        <AuthenticatedUserRedirect>{children}</AuthenticatedUserRedirect>
                    </Suspense>
                </div>
            </main>
        </div>
    );
}

async function AuthenticatedUserRedirect({ children }: { children: ReactNode }) {
    const user = await getCurrentUser();
    if (user) {
        redirect(roleHome[user.role]);
    }
    return children;
}
