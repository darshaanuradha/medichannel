import Link from "next/link";
import { redirect } from "next/navigation";
import { Suspense } from "react";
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
                        <span className="mc-brand-mark mc-brand-mark-light" aria-hidden="true">
                            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="square">
                                <path d="M12 4v16" />
                                <path d="M4 12h16" />
                            </svg>
                        </span>
                        <span className="auth-brand-text">
                            <strong>MediChannel</strong>
                            <small>Lanka Care Hospital</small>
                        </span>
                    </Link>

                    <Link href="/" className="auth-home-link">
                        ← Back to directory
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
                            <span className="auth-highlight-dot" aria-hidden="true" />
                            <span>Live queue numbers and instant clinic updates</span>
                        </li>
                        <li>
                            <span className="auth-highlight-dot" aria-hidden="true" />
                            <span>AES-256 encrypted patient and clinical records</span>
                        </li>
                        <li>
                            <span className="auth-highlight-dot" aria-hidden="true" />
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
