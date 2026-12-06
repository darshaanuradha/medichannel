import PageHeader from "@/components/common/PageHeader";
import PatientDashboardOverview from "@/components/patient/PatientDashboardOverview";

export default function PatientDashboardPage() {
    return (
        <>
            <PageHeader
                title="Welcome to MediChannel"
                description="Track your live appointments, queue status, and personal healthcare details."
            />
            <PatientDashboardOverview />
        </>
    );
}
