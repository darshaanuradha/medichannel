import PageHeader from "@/components/common/PageHeader";
import Link from "next/link";

export default function DoctorPatientsPage() {
    return (
        <>
            <PageHeader
                title="My Patients"
                description="Patients who booked your sessions."
            />

            <div className="content-panel">
                <h3>Patient names are not shown yet</h3>
                <p style={{ color: "#64748b" }}>
                    The backend does not return patient names. Names are stored encrypted
                    and there is no approved way to decrypt them for doctors yet, so this
                    list cannot show who each patient is.
                </p>
                <p style={{ color: "#64748b" }}>
                    To work with your patients, use the appointments page. It shows each
                    appointment with its number and booking reference, and the queue and
                    consultation controls.
                </p>
                <p>
                    <Link href="/doctor/appointments">Go to appointments</Link>
                </p>
            </div>
        </>
    );
}
