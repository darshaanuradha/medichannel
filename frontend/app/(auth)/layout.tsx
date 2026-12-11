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

            <div className="auth-brand">
                <Link href="/">
                    <span className="brand-icon">M</span>
                    MediChannel
                </Link>
            </div>

            <aside className="auth-intro" aria-label="MediChannel account access">
                <span>Patient access</span>
                <h1>Care starts with a clear booking.</h1>
                <p>
                    Sign in to manage appointments, follow your queue, and keep consultation
                    details in one secure place.
                </p>
            </aside>

            <div className="auth-card">
                <Suspense fallback={<p role="status">Loading account access...</p>}>
                    <AuthenticatedUserRedirect>{children}</AuthenticatedUserRedirect>
                </Suspense>
            </div>
            <p className="auth-footer">
                © 2026 MediChannel
            </p>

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