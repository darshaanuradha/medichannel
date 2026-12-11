import { Suspense } from "react";
import AccountProfileView from "@/components/common/AccountProfileView";
import { requireRole } from "@/lib/server-auth";

export default function StaffProfilePage() {
    return (
        <Suspense fallback={<p role="status">Loading profile...</p>}>
            <StaffProfileContent />
        </Suspense>
    );
}

async function StaffProfileContent() {
    const user = await requireRole("MANAGER");
    return (
        <AccountProfileView
            user={user}
            portalTitle="Clinic Operations"
            description="Your signed-in clinic manager account details and portal access."
        />
    );
}
