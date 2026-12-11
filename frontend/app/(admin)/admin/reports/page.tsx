import PageHeader from "@/components/common/PageHeader";
import AuditLog from "./AuditLog";

export default function AdminReportsPage() {
    return (
        <>
            <PageHeader
                title="Audit Log"
                description="Account administration events, newest first. Account ids only; no personal or clinical details."
            />
            <AuditLog />
        </>
    );
}
