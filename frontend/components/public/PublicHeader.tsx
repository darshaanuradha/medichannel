"use client";

import Link from "next/link";
import { useEffect, useState } from "react";

export default function PublicHeader() {
  const [scrolled, setScrolled] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  useEffect(() => {
    function handleScroll() {
      setScrolled(window.scrollY > 12);
    }
    handleScroll();
    window.addEventListener("scroll", handleScroll, { passive: true });
    return () => window.removeEventListener("scroll", handleScroll);
  }, []);

  return (
    <header className={`public-header${scrolled ? " public-header-scrolled" : ""}`}>
      <div className="public-header-inner">
        <Link href="/" className="public-brand" onClick={() => setMobileMenuOpen(false)}>
          <span className="brand-icon brand-icon-clinical" aria-hidden="true">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round">
              <path d="M12 5v14" />
              <path d="M5 12h14" />
            </svg>
          </span>
          <span className="public-brand-text">
            <strong>MediChannel</strong>
            <small>Lanka Care Hospital</small>
          </span>
        </Link>

        <nav className="public-nav-links" aria-label="Primary navigation">
          <a href="#find-doctors">Find a Doctor</a>
          <a href="#specialties">Specialties</a>
          <a href="#how-it-works">How It Works</a>
          <a href="#clinic-notices">Notices</a>
        </nav>

        <div className="public-nav-actions">
          <Link href="/login" className="public-nav-login">
            Sign In
          </Link>
          <Link href="/register" className="primary-button public-nav-cta">
            Create Account
          </Link>
          <button
            type="button"
            className="public-mobile-toggle"
            aria-label={mobileMenuOpen ? "Close menu" : "Open menu"}
            aria-expanded={mobileMenuOpen}
            onClick={() => setMobileMenuOpen((open) => !open)}
          >
            {mobileMenuOpen ? (
              <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">
                <path d="M18 6 6 18" />
                <path d="m6 6 12 12" />
              </svg>
            ) : (
              <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">
                <path d="M4 7h16" />
                <path d="M4 12h16" />
                <path d="M4 17h16" />
              </svg>
            )}
          </button>
        </div>
      </div>

      {mobileMenuOpen && (
        <div className="public-mobile-drawer">
          <a href="#find-doctors" onClick={() => setMobileMenuOpen(false)}>Find a Doctor</a>
          <a href="#specialties" onClick={() => setMobileMenuOpen(false)}>Specialties</a>
          <a href="#how-it-works" onClick={() => setMobileMenuOpen(false)}>How It Works</a>
          <a href="#clinic-notices" onClick={() => setMobileMenuOpen(false)}>Hospital Notices</a>
          <div className="public-mobile-drawer-actions">
            <Link href="/login" className="secondary-button" onClick={() => setMobileMenuOpen(false)}>
              Sign In
            </Link>
            <Link href="/register" className="primary-button" onClick={() => setMobileMenuOpen(false)}>
              Create Account
            </Link>
          </div>
        </div>
      )}
    </header>
  );
}
