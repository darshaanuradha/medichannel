import PageHeader from "@/components/common/PageHeader";
import AccountOverview from "./AccountOverview";

export default function AdminDashboardPage() {
    return (
        <>
            <PageHeader
                title="Administration Dashboard"
                description="Monitor and manage the MediChannel system."
            />
            <AccountOverview />
        </>
    );
}
