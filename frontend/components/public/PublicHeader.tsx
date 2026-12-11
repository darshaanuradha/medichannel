"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import AppIcon, { BrandMark } from "@/components/common/AppIcon";

export default function PublicHeader() {
  const [scrolled, setScrolled] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const headerRef = useRef<HTMLElement>(null);

  useEffect(() => {
    function handleScroll() {
      setScrolled(window.scrollY > 12);
    }
    handleScroll();
    window.addEventListener("scroll", handleScroll, { passive: true });
    return () => window.removeEventListener("scroll", handleScroll);
  }, []);

  useEffect(() => {
    if (!mobileMenuOpen) {
      return;
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setMobileMenuOpen(false);
      }
    }

    function handlePointerDown(event: MouseEvent) {
      if (headerRef.current && !headerRef.current.contains(event.target as Node)) {
        setMobileMenuOpen(false);
      }
    }

    const desktopMedia = window.matchMedia("(min-width: 961px)");
    function handleDesktopChange(event: MediaQueryListEvent) {
      if (event.matches) {
        setMobileMenuOpen(false);
      }
    }

    document.addEventListener("keydown", handleKeyDown);
    document.addEventListener("mousedown", handlePointerDown);
    desktopMedia.addEventListener("change", handleDesktopChange);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("mousedown", handlePointerDown);
      desktopMedia.removeEventListener("change", handleDesktopChange);
    };
  }, [mobileMenuOpen]);

  return (
    <>
      <header
        ref={headerRef}
        className={`public-header${scrolled ? " public-header-scrolled" : ""}${mobileMenuOpen ? " public-header-menu-open" : ""}`}
      >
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
              aria-controls="public-mobile-nav"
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
          <div id="public-mobile-nav" className="public-mobile-drawer">
            <nav className="public-mobile-drawer-links" aria-label="Mobile navigation">
              <a href="#find-doctors" onClick={() => setMobileMenuOpen(false)}>
                <span>Find a Doctor</span>
                <AppIcon name="chevron-right" size={16} />
              </a>
              <a href="#specialties" onClick={() => setMobileMenuOpen(false)}>
                <span>Specialties</span>
                <AppIcon name="chevron-right" size={16} />
              </a>
              <a href="#how-it-works" onClick={() => setMobileMenuOpen(false)}>
                <span>How It Works</span>
                <AppIcon name="chevron-right" size={16} />
              </a>
              <a href="#clinic-notices" onClick={() => setMobileMenuOpen(false)}>
                <span>Hospital Notices</span>
                <AppIcon name="chevron-right" size={16} />
              </a>
            </nav>

            <div className="public-mobile-drawer-actions">
              <Link
                href="/login"
                className="secondary-button public-mobile-drawer-btn"
                onClick={() => setMobileMenuOpen(false)}
              >
                Sign In
              </Link>
              <Link
                href="/register"
                className="primary-button public-mobile-drawer-btn"
                onClick={() => setMobileMenuOpen(false)}
              >
                Create Account
              </Link>
            </div>
          </div>
        )}
      </header>

      {mobileMenuOpen && (
        <div
          className="public-mobile-backdrop"
          aria-hidden="true"
          onClick={() => setMobileMenuOpen(false)}
        />
      )}
    </>
  );
}
