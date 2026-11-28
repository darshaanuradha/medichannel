import DashboardLayout from "@/components/common/DashboardLayout";
import { requireRole } from "@/lib/server-auth";
import { Suspense } from "react";
import type { CurrentUser } from "@/lib/auth-contract";
import type { ReactNode } from "react";

export default function DoctorLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <Suspense fallback={<p role="status">Checking your account...</p>}>
            <ProtectedDoctorLayout>{children}</ProtectedDoctorLayout>
        </Suspense>
    );
}

async function ProtectedDoctorLayout({ children }: { children: ReactNode }) {
    const user: CurrentUser = await requireRole("DOCTOR");
    return (
        <DashboardLayout role="doctor" title="Doctor Portal" user={user}>
            {children}
        </DashboardLayout>
    );
}