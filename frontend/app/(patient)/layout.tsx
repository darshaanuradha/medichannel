import DashboardLayout from "@/components/common/DashboardLayout";
import { requireRole } from "@/lib/server-auth";
import { Suspense } from "react";
import type { CurrentUser } from "@/lib/auth-contract";
import type { ReactNode } from "react";

export default function PatientLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <Suspense fallback={<p role="status">Checking your account...</p>}>
            <ProtectedPatientLayout>{children}</ProtectedPatientLayout>
        </Suspense>
    );
}

async function ProtectedPatientLayout({ children }: { children: ReactNode }) {
    const user: CurrentUser = await requireRole("CUSTOMER");
    return (
        <DashboardLayout role="patient" title="Patient Portal" user={user}>
            {children}
        </DashboardLayout>
    );
}