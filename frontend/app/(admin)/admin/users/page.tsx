import PageHeader from "@/components/common/PageHeader";
import AdminStaffManagement from "@/components/admin/AdminStaffManagement";

export default function AdminUsersPage() {
    return (
        <>
            <PageHeader
                title="User Management"
                description="Create and manage MediChannel staff accounts."
            />
            <AdminStaffManagement />
        </>
    );
}