"use client";

import { Suspense, useState } from "react";
import { useSearchParams } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import AppointmentHistorySection from "@/components/patient/AppointmentHistorySection";
import BookAppointmentFlow from "@/components/patient/BookAppointmentFlow";

function PatientAppointmentsContent() {
  const searchParams = useSearchParams();
  const rawSessionId = searchParams.get("sessionId");
  const initialSessionId =
    rawSessionId && /^[1-9]\d{0,15}$/.test(rawSessionId)
      ? Number(rawSessionId)
      : null;

  const [activeTab, setActiveTab] = useState<"history" | "book">(
    initialSessionId !== null ? "book" : "history",
  );
  const [historyRefresh, setHistoryRefresh] = useState(0);

  return (
    <div className="booking-page-stack">
      <div className="segmented-tabs" role="tablist" aria-label="Appointments workspace">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === "history"}
          className={activeTab === "history" ? "tab-button tab-button-active" : "tab-button"}
          onClick={() => setActiveTab("history")}
        >
          My Appointments &amp; Live Queue
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === "book"}
          className={activeTab === "book" ? "tab-button tab-button-active" : "tab-button"}
          onClick={() => setActiveTab("book")}
        >
          Book New Appointment
        </button>
      </div>

      {activeTab === "history" ? (
        <AppointmentHistorySection
          refreshTrigger={historyRefresh}
          onStartBooking={() => setActiveTab("book")}
        />
      ) : (
        <BookAppointmentFlow
          initialSessionId={initialSessionId}
          onBooked={() => setHistoryRefresh((current) => current + 1)}
        />
      )}
    </div>
  );
}

export default function PatientAppointmentsPage() {
  return (
    <div className="dashboard-section">
      <PageHeader
        title="My Appointments"
        description="Track your upcoming and past appointments, follow live queue numbers, or book a new physical or online session."
      />
      <Suspense fallback={<p className="discovery-status" role="status">Loading appointments...</p>}>
        <PatientAppointmentsContent />
      </Suspense>
    </div>
  );
}
