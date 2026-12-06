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
    <div className="dashboard-section">
      <div className="no-print">
        <PageHeader
          title="Consultation Summary & Feedback"
          description="Review or print your completed visit summary and prescription, and share feedback with your doctor."
        />
      </div>

      {parsedId === null ? (
        <section className="consultation-card no-print" role="alert">
          <p className="auth-error">Invalid appointment identifier.</p>
          <Link href="/patient/appointments" className="secondary-button">
            Back to Appointments
          </Link>
        </section>
      ) : (
        <ConsultationSummaryView appointmentId={parsedId} />
      )}
    </div>
  );
}
