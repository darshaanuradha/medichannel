import PageHeader from "@/components/common/PageHeader";
import ManagerSpecialisationsPanel from "@/components/manager/ManagerSpecialisationsPanel";

export default function StaffSpecialisationsPage() {
  return (
    <>
      <PageHeader
        title="Specialisations"
        description="Manage medical specialisations offered at MediChannel."
      />
      <ManagerSpecialisationsPanel />
    </>
  );
}
