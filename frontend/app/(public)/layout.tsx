import { ReactNode } from "react";
import Link from "next/link";
import PublicHeader from "@/components/public/PublicHeader";

export default function PublicLayout({
    children,
}: {
    children: ReactNode;
}) {
    return (
        <div className="public-layout">
            <PublicHeader />

            <main className="public-main">{children}</main>

            <footer className="public-footer-modern">
                <div className="public-footer-grid">
                    <div className="footer-brand-col">
                        <Link href="/" className="public-brand">
                            <span className="mc-brand-mark mc-brand-mark-light" aria-hidden="true">
                                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="square">
                                    <path d="M12 4v16" />
                                    <path d="M4 12h16" />
                                </svg>
                            </span>
                            <span className="public-brand-text">
                                <strong>MediChannel</strong>
                                <small>Lanka Care Hospital</small>
                            </span>
                        </Link>
                        <p className="footer-tagline">
                            Specialist channelling and live queue coordination for in-clinic
                            rooms and online consultations at Lanka Care Hospital.
                        </p>
                    </div>

                    <div className="footer-links-col">
                        <h4>Patient Services</h4>
                        <ul>
                            <li><a href="#find-doctors">Find a Doctor</a></li>
                            <li><a href="#specialties">Medical Specialties</a></li>
                            <li><a href="#how-it-works">How Channelling Works</a></li>
                            <li><a href="#clinic-notices">Hospital Notices</a></li>
                        </ul>
                    </div>

                    <div className="footer-links-col">
                        <h4>Account Access</h4>
                        <ul>
                            <li><Link href="/login">Patient Sign In</Link></li>
                            <li><Link href="/register">Create Patient Account</Link></li>
                            <li><Link href="/login">Doctor &amp; Staff Portal</Link></li>
                            <li><Link href="/activate-staff">Staff Activation</Link></li>
                        </ul>
                    </div>

                    <div className="footer-links-col">
                        <h4>Clinic Hours</h4>
                        <p className="footer-info-line">OPD &amp; Channelling Desk: 7:00 AM – 10:00 PM</p>
                        <p className="footer-info-line">Online Consultations: Daily (Asia/Colombo)</p>
                        <p className="footer-info-line">Lanka Care Hospital · Colombo, Sri Lanka</p>
                    </div>
                </div>

                <div className="public-footer-bottom">
                    <span>© 2026 MediChannel · Lanka Care Hospital.</span>
                    <span>All session times in Sri Lanka Time (Asia/Colombo)</span>
                </div>
            </footer>
        </div>
    );
}
