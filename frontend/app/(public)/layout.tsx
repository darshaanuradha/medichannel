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
                <div className="landing-container public-footer-grid">
                    <div className="footer-brand-col">
                        <Link href="/" className="public-brand">
                            <span className="brand-icon brand-icon-clinical" aria-hidden="true">
                                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round">
                                    <path d="M12 5v14" />
                                    <path d="M5 12h14" />
                                </svg>
                            </span>
                            <span className="public-brand-text">
                                <strong>MediChannel</strong>
                                <small>Lanka Care Hospital</small>
                            </span>
                        </Link>
                        <p className="footer-tagline">
                            Modern hospital channelling and consultation management connecting
                            patients with SLMC-verified specialists for both in-clinic and online care.
                        </p>
                    </div>

                    <div className="footer-links-col">
                        <h4>Patient Services</h4>
                        <ul>
                            <li><a href="#find-doctors">Find a Doctor</a></li>
                            <li><a href="#specialties">Medical Specialties</a></li>
                            <li><a href="#how-it-works">How Channeling Works</a></li>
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
                        <p className="footer-info-line">OPD &amp; Channeling Desk: 7:00 AM – 10:00 PM</p>
                        <p className="footer-info-line">Online Consultations: Daily (Asia/Colombo)</p>
                        <p className="footer-info-line">Lanka Care Hospital · Colombo, Sri Lanka</p>
                    </div>
                </div>

                <div className="landing-container public-footer-bottom">
                    <span>© 2026 MediChannel · Lanka Care Hospital. All rights reserved.</span>
                    <span>Encrypted Clinical Records · Real-Time Queue System</span>
                </div>
            </footer>
        </div>
    );
}
