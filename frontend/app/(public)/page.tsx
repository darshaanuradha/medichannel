import Link from "next/link";
import DoctorSearchSection from "@/components/public/DoctorSearchSection";
import PublicNoticesSection from "@/components/public/PublicNoticesSection";

export default function HomePage() {
    return (
        <>
            <section className="hero">

                <div className="hero-content">

                    <span className="hero-label">
                        HEALTHCARE APPOINTMENT PLATFORM
                    </span>

                    <h1>
                        Your Health,
                        <br />
                        Our <span>Priority.</span>
                    </h1>

                    <p>
                        MediChannel makes hospital appointments easier.
                        Connect with doctors, manage appointments and
                        organize your healthcare journey in one place.
                    </p>

                    <div className="hero-actions">

                        <a href="#find-doctors" className="primary-button">
                            Find a Doctor
                        </a>

                        <Link href="/register" className="secondary-button">
                            Create Account
                        </Link>

                    </div>

                </div>

                <div className="hero-visual">
                    <div className="hero-medical-icon">⚕</div>

                    <h3>Healthcare Made Simple</h3>

                    <p>
                        Search physical and online channelling sessions with
                        live slot availability across Lanka Care Hospital.
                    </p>
                </div>

            </section>

            <DoctorSearchSection />
            <PublicNoticesSection />
        </>
    );
}
