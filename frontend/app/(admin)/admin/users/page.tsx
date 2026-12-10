import PageHeader from "@/components/common/PageHeader";
import AccountManager from "./AccountManager";

export default function AdminUsersPage() {
    return (
        <>
            <PageHeader
                title="User Management"
                description="Create staff accounts and manage account access."
            />
            <AccountManager />
        </>
    );
}
