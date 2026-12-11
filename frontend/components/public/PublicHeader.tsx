"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import AppIcon, { BrandMark } from "@/components/common/AppIcon";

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
          <BrandMark />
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
              <AppIcon name="close" size={20} />
            ) : (
              <AppIcon name="menu" size={20} />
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
