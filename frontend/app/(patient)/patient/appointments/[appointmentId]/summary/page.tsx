import Link from "next/link";
import PageHeader from "@/components/common/PageHeader";
import ConsultationSummaryView from "@/components/patient/ConsultationSummaryView";

interface PageProps {
  params: Promise<{ appointmentId: string }>;
}

export default async function PatientAppointmentSummaryPage({ params }: PageProps) {
  const { appointmentId } = await params;
  const parsedId = /^[1-9]\d{0,15}$/.test(appointmentId) ? Number(appointmentId) : null;

  return (
    <>
      <PageHeader
        title="Consultation Summary & Feedback"
        description="Review or print your visit summary and prescription, and share feedback with your doctor."
      />
      {parsedId === null ? (
        <section className="content-panel" role="alert">
          <p className="booking-notice booking-notice-error">Invalid appointment identifier.</p>
          <div style={{ marginTop: "12px" }}>
            <Link href="/patient/appointments" className="booking-button">
              Back to Appointments
            </Link>
          </div>
        </section>
      ) : (
        <ConsultationSummaryView appointmentId={parsedId} />
      )}
    </>
  );
}
