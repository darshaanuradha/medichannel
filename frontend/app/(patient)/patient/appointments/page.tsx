"use client";

import { Suspense } from "react";
import { useSearchParams } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import BookAppointmentFlow from "@/components/patient/BookAppointmentFlow";

function PatientAppointmentsContent() {
  const searchParams = useSearchParams();
  const rawSessionId = searchParams.get("sessionId");
  const initialSessionId =
    rawSessionId && /^[1-9]\d{0,15}$/.test(rawSessionId)
      ? Number(rawSessionId)
      : null;

  return <BookAppointmentFlow initialSessionId={initialSessionId} />;
}

export default function PatientAppointmentsPage() {
  return (
    <div className="dashboard-section">
      <PageHeader
        title="Book an Appointment"
        description="Reserve a physical or online channelling session and receive your allocated appointment number and estimated consultation time."
      />
      <Suspense fallback={<p className="discovery-status" role="status">Loading booking workspace...</p>}>
        <PatientAppointmentsContent />
      </Suspense>
    </div>
  );
}
