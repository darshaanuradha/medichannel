import PageHeader from "@/components/common/PageHeader";
import AccountOverview from "./AccountOverview";
import SystemOverview from "./SystemOverview";

export default function AdminDashboardPage() {
    return (
        <>
            <PageHeader
                title="Administration Dashboard"
                description="Monitor and manage the MediChannel system."
            />
            <AccountOverview />
            <SystemOverview />
        </>
    );
}
