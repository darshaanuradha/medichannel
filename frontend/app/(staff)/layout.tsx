import DashboardLayout from "@/components/common/DashboardLayout";
import { requireRole } from "@/lib/server-auth";
import { Suspense } from "react";
import type { CurrentUser } from "@/lib/auth-contract";
import type { ReactNode } from "react";

export default function StaffLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <Suspense fallback={<p role="status">Checking your account...</p>}>
            <ProtectedStaffLayout>{children}</ProtectedStaffLayout>
        </Suspense>
    );
}

async function ProtectedStaffLayout({ children }: { children: ReactNode }) {
    const user: CurrentUser = await requireRole("MANAGER");
    return (
        <DashboardLayout role="staff" title="Staff Portal" user={user}>
            {children}
        </DashboardLayout>
    );
}