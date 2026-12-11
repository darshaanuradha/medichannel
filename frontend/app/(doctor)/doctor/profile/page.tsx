import { Suspense } from "react";
import AccountProfileView from "@/components/common/AccountProfileView";
import { requireRole } from "@/lib/server-auth";

export default function DoctorProfilePage() {
    return (
        <Suspense fallback={<p role="status">Loading profile...</p>}>
            <DoctorProfileContent />
        </Suspense>
    );
}

async function DoctorProfileContent() {
    const user = await requireRole("DOCTOR");
    return (
        <AccountProfileView
            user={user}
            portalTitle="Doctor Portal"
            description="Your signed-in doctor account details and portal access."
        />
    );
}
