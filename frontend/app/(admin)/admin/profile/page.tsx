import { Suspense } from "react";
import AccountProfileView from "@/components/common/AccountProfileView";
import { requireRole } from "@/lib/server-auth";

export default function AdminProfilePage() {
    return (
        <Suspense fallback={<p role="status">Loading profile...</p>}>
            <AdminProfileContent />
        </Suspense>
    );
}

async function AdminProfileContent() {
    const user = await requireRole("ADMIN");
    return (
        <AccountProfileView
            user={user}
            portalTitle="System Administration"
            description="Your signed-in administrator account details and portal access."
        />
    );
}
