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
    <>
      <PageHeader
        title="Private Online Consultation"
        description="Private chat restricted to you and your assigned doctor."
      />
      {parsedId === null ? (
        <section className="content-panel" role="alert">
          <p className="booking-notice booking-notice-error">
            Invalid consultation appointment identifier.
          </p>
          <div style={{ marginTop: "12px" }}>
            <Link href="/patient/appointments" className="booking-button">
              Back to Appointments
            </Link>
          </div>
        </section>
      ) : (
        <ConsultationRoomView appointmentId={parsedId} />
      )}
    </>
  );
}
