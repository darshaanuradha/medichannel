import Link from "next/link";
import PageHeader from "@/components/common/PageHeader";
import ConsultationRoomView from "@/components/patient/ConsultationRoomView";

interface PageProps {
  params: Promise<{ appointmentId: string }>;
}

export default async function PatientConsultationPage({ params }: PageProps) {
  const { appointmentId } = await params;
  const parsedId = /^[1-9]\d{0,15}$/.test(appointmentId) ? Number(appointmentId) : null;

  return (
    <div className="dashboard-section">
      <PageHeader
        title="Private Online Consultation"
        description="End-to-end private chat restricted to you and your assigned doctor."
      />

      {parsedId === null ? (
        <section className="consultation-card" role="alert">
          <p className="auth-error">Invalid consultation appointment identifier.</p>
          <Link href="/patient/appointments" className="secondary-button">
            Back to Appointments
          </Link>
        </section>
      ) : (
        <ConsultationRoomView appointmentId={parsedId} />
      )}
    </div>
  );
}
