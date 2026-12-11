import PageHeader from "@/components/common/PageHeader";
import AdminUsersTabs from "./AdminUsersTabs";

export default function AdminUsersPage() {
    return (
        <>
            <PageHeader
                title="User Management"
                description="Search and manage accounts, reset or unlock access, and issue staff activation codes."
            />
            <AdminUsersTabs />
        </>
    );
}
