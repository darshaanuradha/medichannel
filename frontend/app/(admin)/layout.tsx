import DashboardLayout from "@/components/common/DashboardLayout";
import { requireRole } from "@/lib/server-auth";
import { Suspense } from "react";
import type { CurrentUser } from "@/lib/auth-contract";
import type { ReactNode } from "react";

export default function AdminLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <Suspense fallback={<p role="status">Checking your account...</p>}>
            <ProtectedAdminLayout>{children}</ProtectedAdminLayout>
        </Suspense>
    );
}

async function ProtectedAdminLayout({ children }: { children: ReactNode }) {
    const user: CurrentUser = await requireRole("ADMIN");
    return (
        <DashboardLayout role="admin" title="Administration Portal" user={user}>
            {children}
        </DashboardLayout>
    );
}