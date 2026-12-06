"use client";

import type { CustomerConsultationSummary } from "@/lib/consultation-summary";
import { formatSessionTime } from "@/lib/public-discovery";

interface PrintableVisitSummaryProps {
  summary: CustomerConsultationSummary;
}

export default function PrintableVisitSummary({ summary }: PrintableVisitSummaryProps) {
  function handlePrint() {
    window.print();
  }

  return (
    <article className="visit-summary-sheet" aria-label="Consultation summary and prescription">
      <header className="visit-summary-header">
        <div>
          <span className="eyebrow">MediChannel · Official Post-Visit Record</span>
          <h2>Consultation Summary &amp; Prescription</h2>
          <p className="doctor-meta">
            Booking Ref: <strong>{summary.bookingReference}</strong> · Appointment #{summary.appointmentNumber}
          </p>
        </div>

        <button
          type="button"
          className="primary-button no-print"
          onClick={handlePrint}
        >
          Print Summary / Prescription
        </button>
      </header>

      <dl className="detail-grid visit-meta-grid">
        {summary.patientFullName && (
          <div>
            <dt>Patient</dt>
            <dd>{summary.patientFullName}</dd>
          </div>
        )}
        <div>
          <dt>Consulting Doctor</dt>
          <dd>
            {summary.doctorName} ({summary.specialisationName})
          </dd>
        </div>
        <div>
          <dt>SLMC Registration</dt>
          <dd>{summary.doctorSlmcNumber}</dd>
        </div>
        <div>
          <dt>Visit Date &amp; Session</dt>
          <dd>
            {summary.sessionDate} · {formatSessionTime(summary.startTime)} –{" "}
            {formatSessionTime(summary.endTime)} ({summary.sessionType})
          </dd>
        </div>
      </dl>

      <div className="clinical-sections">
        <section className="clinical-section">
          <h3>Diagnosis</h3>
          <p className="clinical-text">
            {summary.diagnosis || "No diagnosis notes were recorded for this visit."}
          </p>
        </section>

        <section className="clinical-section">
          <h3>Medical Advice</h3>
          <p className="clinical-text">
            {summary.advice || "No additional medical advice was recorded for this visit."}
          </p>
        </section>

        <section className="clinical-section prescription-box">
          <h3>Prescription</h3>
          <p className="clinical-text">
            {summary.prescription || "No prescription was issued for this visit."}
          </p>
        </section>
      </div>

      <footer className="visit-summary-footer">
        <span>
          This record contains only your single completed consultation ({summary.bookingReference})
          and is restricted to you and your treating doctor.
        </span>
      </footer>
    </article>
  );
}
