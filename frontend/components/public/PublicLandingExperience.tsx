"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent, ReactNode } from "react";
import DoctorSearchSection, {
  DEFAULT_DOCTOR_FILTERS,
} from "@/components/public/DoctorSearchSection";
import PublicFeedbackSection from "@/components/public/PublicFeedbackSection";
import PublicNoticesSection from "@/components/public/PublicNoticesSection";
import SessionDetailModal from "@/components/public/SessionDetailModal";
import { apiGet } from "@/lib/api";
import {
  formatFriendlySessionDate,
  formatSessionTime,
  getColomboIsoDate,
  getDoctorInitials,
} from "@/lib/public-discovery";
import type {
  DoctorSearchFilters,
  PublicDoctorDiscoveryItem,
  PublicDoctorSearchResponse,
  PublicSpecialisation,
} from "@/lib/public-discovery";

function getSpecialtyIcon(name: string): ReactNode {
  const lower = name.toLowerCase();
  if (lower.includes("cardio") || lower.includes("heart")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z" />
        <path d="M3.22 12H9.5l.5-1 2 4.5 2-7 1.5 3.5h5.27" />
      </svg>
    );
  }
  if (lower.includes("neuro") || lower.includes("psych") || lower.includes("brain")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M12 5a3 3 0 1 0-5.997.125 4 4 0 0 0-2.526 5.77 4 4 0 0 0 .556 6.588A4 4 0 1 0 12 18Z" />
        <path d="M12 5a3 3 0 1 1 5.997.125 4 4 0 0 1 2.526 5.77 4 4 0 0 1-.556 6.588A4 4 0 1 1 12 18Z" />
      </svg>
    );
  }
  if (lower.includes("pediat") || lower.includes("child")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <circle cx="12" cy="8" r="5" />
        <path d="M20 21a8 8 0 0 0-16 0" />
      </svg>
    );
  }
  if (lower.includes("derma") || lower.includes("skin")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M12 2.69l5.66 5.66a8 8 0 1 1-11.31 0z" />
      </svg>
    );
  }
  if (lower.includes("ortho") || lower.includes("bone") || lower.includes("surg")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M18 4a2 2 0 1 1-2.83 2.83L6.83 15.17A2 2 0 1 1 4 18a2 2 0 1 1 2.83-2.83l8.34-8.34A2 2 0 1 1 18 4Z" />
      </svg>
    );
  }
  if (lower.includes("eye") || lower.includes("ophthal")) {
    return (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z" />
        <circle cx="12" cy="12" r="3" />
      </svg>
    );
  }
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M4.8 2.3A.3.3 0 1 0 5 2H4a2 2 0 0 0-2 2v5a6 6 0 0 0 6 6v0a6 6 0 0 0 6-6V4a2 2 0 0 0-2-2h-1a.2.2 0 1 0 .3.3" />
      <path d="M8 15v1a6 6 0 0 0 6 6v0a6 6 0 0 0 6-6v-4" />
      <circle cx="20" cy="10" r="2" />
    </svg>
  );
}

const BOOKING_STEPS = [
  {
    number: "01",
    title: "Check Your Doctor Instantly",
    description:
      "Search by consultant name, SLMC number, or specialty and confirm real-time open slots in seconds.",
  },
  {
    number: "02",
    title: "Pick In-Clinic or Online",
    description:
      "Compare hospital consultation rooms, fees, and video sessions across dates — transparent pricing upfront.",
  },
  {
    number: "03",
    title: "Get Token & Track Live Queue",
    description:
      "Receive your appointment number immediately, watch the live clinic queue, and access digital notes after your visit.",
  },
];

export default function PublicLandingExperience() {
  const [specialisations, setSpecialisations] = useState<PublicSpecialisation[]>([]);
  const [sharedFilters, setSharedFilters] = useState<DoctorSearchFilters>(DEFAULT_DOCTOR_FILTERS);

  // Hero instant doctor check state
  const [heroQuery, setHeroQuery] = useState("");
  const [heroSpec, setHeroSpec] = useState("");
  const [heroDate, setHeroDate] = useState("");
  const [quickMatches, setQuickMatches] = useState<PublicDoctorDiscoveryItem[]>([]);
  const [quickCheckOpen, setQuickCheckOpen] = useState(false);
  const [quickChecking, setQuickChecking] = useState(false);
  const [quickTotal, setQuickTotal] = useState(0);
  const [heroModalSessionId, setHeroModalSessionId] = useState<number | null>(null);

  // Live clinic counters derived from initial discovery response
  const [clinicStats, setClinicStats] = useState({
    doctorsCount: 0,
    openSessionsCount: 0,
    loaded: false,
  });

  const heroSearchContainerRef = useRef<HTMLDivElement | null>(null);
  const quickDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [todayColombo, setTodayColombo] = useState("");

  useEffect(() => {
    const frame = window.requestAnimationFrame(() => {
      setTodayColombo(getColomboIsoDate(0));
    });
    return () => window.cancelAnimationFrame(frame);
  }, []);

  useEffect(() => {
    let cancelled = false;
    async function loadSpecialisations() {
      try {
        const data = await apiGet<PublicSpecialisation[]>("/public/specialisations");
        if (!cancelled) {
          setSpecialisations(data);
        }
      } catch {
        // Non-blocking fallback
      }
    }
    void loadSpecialisations();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    function handleOutsideClick(event: MouseEvent) {
      if (
        heroSearchContainerRef.current
        && event.target instanceof Node
        && !heroSearchContainerRef.current.contains(event.target)
      ) {
        setQuickCheckOpen(false);
      }
    }
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  useEffect(() => {
    return () => {
      if (quickDebounceRef.current) {
        clearTimeout(quickDebounceRef.current);
      }
    };
  }, []);

  // Scroll-reveal observer for smooth, accessible section entrances
  useEffect(() => {
    if (typeof window === "undefined") {
      return;
    }
    const elements = Array.from(document.querySelectorAll<HTMLElement>("[data-reveal]")).filter(
      (el) => !el.classList.contains("is-revealed"),
    );
    if (elements.length === 0) {
      return;
    }
    if (!("IntersectionObserver" in window)) {
      elements.forEach((el) => el.classList.add("is-revealed"));
      return;
    }
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add("is-revealed");
            observer.unobserve(entry.target);
          }
        }
      },
      { threshold: 0.08, rootMargin: "0px 0px -24px 0px" },
    );
    elements.forEach((el) => observer.observe(el));
    return () => observer.disconnect();
  }, [specialisations.length]);

  const handleInitialResultsLoaded = useCallback((response: PublicDoctorSearchResponse) => {
    setClinicStats((prev) => {
      if (prev.loaded) return prev;
      const openSessions = response.items.reduce(
        (sum, doc) => sum + doc.sessions.filter((s) => s.bookingOpen).length,
        0,
      );
      return {
        doctorsCount: response.totalItems,
        openSessionsCount: openSessions,
        loaded: true,
      };
    });
  }, []);

  function runHeroQuickLookup(queryText: string, specId: string) {
    if (quickDebounceRef.current) {
      clearTimeout(quickDebounceRef.current);
    }
    const trimmed = queryText.trim();
    if (trimmed.length < 2 && !specId) {
      setQuickMatches([]);
      setQuickTotal(0);
      setQuickChecking(false);
      setQuickCheckOpen(false);
      return;
    }
    setQuickChecking(true);
    setQuickCheckOpen(true);

    quickDebounceRef.current = setTimeout(() => {
      const params = new URLSearchParams();
      if (trimmed) params.set("name", trimmed);
      if (specId) params.set("specialisation", specId);
      params.set("size", "5");
      params.set("page", "0");

      void apiGet<PublicDoctorSearchResponse>(`/public/doctors?${params.toString()}`)
        .then((res) => {
          setQuickMatches(res.items);
          setQuickTotal(res.totalItems);
        })
        .catch(() => {
          setQuickMatches([]);
          setQuickTotal(0);
        })
        .finally(() => {
          setQuickChecking(false);
        });
    }, 240);
  }

  function scrollToDirectory() {
    const target = document.getElementById("find-doctors");
    if (target) {
      target.scrollIntoView({ behavior: "smooth", block: "start" });
    }
  }

  function handleHeroSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setQuickCheckOpen(false);
    setSharedFilters({
      ...sharedFilters,
      name: heroQuery.trim(),
      specialisation: heroSpec,
      date: heroDate,
      page: 0,
    });
    scrollToDirectory();
  }

  function handleSelectSpecialtyTile(specId: string) {
    const nextSpec = sharedFilters.specialisation === specId ? "" : specId;
    setHeroSpec(nextSpec);
    setSharedFilters({
      ...sharedFilters,
      specialisation: nextSpec,
      page: 0,
    });
    scrollToDirectory();
  }

  return (
    <div className="landing-page">
      {/* HERO SECTION */}
      <section className="hero-modern" aria-labelledby="hero-headline">
        <div className="hero-ambient-bg" aria-hidden="true">
          <div className="hero-blob hero-blob-1" />
          <div className="hero-blob hero-blob-2" />
          <div className="hero-grid-pattern" />
        </div>

        <div className="landing-container hero-modern-inner">
          <div className="hero-left">
            <div className="hero-eyebrow-badge">
              <span className="live-pulse-dot" aria-hidden="true" />
              LANKA CARE HOSPITAL · DIGITAL CHANNELLING
            </div>

            <h1 id="hero-headline" className="hero-headline">
              Book the Right Doctor,{" "}
              <span className="hero-headline-accent">Without the Wait.</span>
            </h1>

            <p className="hero-subcopy">
              Check instantly if your preferred specialist is available, compare in-clinic and
              online sessions with live remaining slots, and track your queue token in real time.
            </p>

            {/* ABOVE-THE-FOLD INSTANT DOCTOR CHECKER */}
            <div ref={heroSearchContainerRef} className="hero-finder-wrapper">
              <form className="hero-finder-bar" onSubmit={handleHeroSubmit} aria-label="Quick doctor availability checker">
                <div className="hero-finder-field hero-finder-input-col">
                  <label htmlFor="hero-doctor-check" className="sr-only">
                    Check if your doctor is available
                  </label>
                  <span className="hero-field-icon" aria-hidden="true">
                    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                      <circle cx="11" cy="11" r="8" />
                      <path d="m21 21-4.35-4.35" />
                    </svg>
                  </span>
                  <input
                    id="hero-doctor-check"
                    type="text"
                    placeholder="Is my doctor available? Type name (e.g. Dr. Perera)..."
                    value={heroQuery}
                    onFocus={() => {
                      if (heroQuery.trim().length >= 2 || heroSpec) {
                        setQuickCheckOpen(true);
                      }
                    }}
                    onChange={(event) => {
                      const val = event.target.value;
                      setHeroQuery(val);
                      runHeroQuickLookup(val, heroSpec);
                    }}
                    autoComplete="off"
                  />
                </div>

                <div className="hero-finder-divider" aria-hidden="true" />

                <div className="hero-finder-field hero-finder-select-col">
                  <label htmlFor="hero-specialty-select" className="sr-only">
                    Specialisation
                  </label>
                  <select
                    id="hero-specialty-select"
                    value={heroSpec}
                    onChange={(event) => {
                      const val = event.target.value;
                      setHeroSpec(val);
                      runHeroQuickLookup(heroQuery, val);
                    }}
                  >
                    <option value="">All Specialties</option>
                    {specialisations.map((spec) => (
                      <option key={spec.id} value={String(spec.id)}>
                        {spec.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="hero-finder-divider" aria-hidden="true" />

                <div className="hero-finder-field hero-finder-date-col">
                  <label htmlFor="hero-date-select" className="sr-only">
                    Preferred date
                  </label>
                  <input
                    id="hero-date-select"
                    type="date"
                    min={todayColombo || undefined}
                    value={heroDate}
                    onChange={(event) => setHeroDate(event.target.value)}
                    aria-label="Preferred date"
                  />
                </div>

                <button type="submit" className="primary-button hero-finder-submit">
                  Check Availability
                </button>
              </form>

              {/* LIVE INSTANT DOCTOR CHECK DROPDOWN */}
              {quickCheckOpen && (
                <div className="hero-quick-dropdown" role="region" aria-label="Instant doctor availability results">
                  <div className="quick-dropdown-header">
                    {quickChecking ? (
                      <span>Checking hospital roster...</span>
                    ) : quickTotal > 0 ? (
                      <span>
                        <strong>{quickTotal}</strong> matching specialist
                        {quickTotal === 1 ? "" : "s"} on roster
                      </span>
                    ) : (
                      <span>
                        No doctor found matching &ldquo;{heroQuery.trim()}&rdquo;
                      </span>
                    )}
                    <button
                      type="button"
                      className="quick-dropdown-close"
                      onClick={() => setQuickCheckOpen(false)}
                    >
                      Close
                    </button>
                  </div>

                  {quickChecking ? (
                    <div className="quick-dropdown-loading">
                      <div className="skeleton-line skeleton-w-80" />
                      <div className="skeleton-line skeleton-w-60" />
                    </div>
                  ) : quickMatches.length > 0 ? (
                    <ul className="quick-dropdown-list">
                      {quickMatches.map((doc) => {
                        const openSession = doc.sessions.find(
                          (s) => s.bookingOpen && s.numbersRemaining > 0,
                        );
                        const nextFriendly = openSession
                          ? formatFriendlySessionDate(openSession.sessionDate, todayColombo)
                          : null;
                        return (
                          <li key={doc.id} className="quick-match-item">
                            <button
                              type="button"
                              className="quick-match-main"
                              onClick={() => {
                                setQuickCheckOpen(false);
                                setHeroQuery(doc.displayName);
                                setSharedFilters({
                                  ...DEFAULT_DOCTOR_FILTERS,
                                  name: doc.displayName,
                                  date: heroDate,
                                });
                                scrollToDirectory();
                              }}
                            >
                              <span className="doctor-avatar doctor-avatar-sm" aria-hidden="true">
                                {getDoctorInitials(doc.displayName)}
                              </span>
                              <span className="quick-match-text">
                                <strong>{doc.displayName}</strong>
                                <small>
                                  {doc.specialisationName} · SLMC {doc.slmcNumber}
                                </small>
                              </span>
                            </button>
                            <div className="quick-match-status">
                              {openSession ? (
                                <button
                                  type="button"
                                  className="quick-match-slot-btn"
                                  onClick={() => {
                                    setQuickCheckOpen(false);
                                    setHeroModalSessionId(openSession.id);
                                  }}
                                >
                                  <span className="avail-dot" aria-hidden="true" />
                                  {nextFriendly?.relativeTag ?? nextFriendly?.label} ·{" "}
                                  {formatSessionTime(openSession.startTime)} ({openSession.numbersRemaining} left)
                                </button>
                              ) : (
                                <span className="quick-match-none">No open slots yet</span>
                              )}
                            </div>
                          </li>
                        );
                      })}
                    </ul>
                  ) : (
                    <div className="quick-dropdown-empty">
                      <p>
                        Try searching by last name (e.g., &ldquo;Perera&rdquo;), specialty, or browse all departments below.
                      </p>
                    </div>
                  )}
                </div>
              )}
            </div>

            {/* QUICK SPECIALTY CHIPS BELOW HERO SEARCH */}
            {specialisations.length > 0 && (
              <div className="hero-popular-row">
                <span>Popular:</span>
                {specialisations.slice(0, 5).map((spec) => (
                  <button
                    key={spec.id}
                    type="button"
                    className="hero-popular-chip"
                    onClick={() => handleSelectSpecialtyTile(String(spec.id))}
                  >
                    {spec.name}
                  </button>
                ))}
              </div>
            )}

            <div className="hero-trust-strip">
              <div className="hero-trust-metric">
                <strong>{clinicStats.loaded && clinicStats.doctorsCount > 0 ? `${clinicStats.doctorsCount}+` : "Verified"}</strong>
                <span>Active Consultants</span>
              </div>
              <div className="hero-trust-sep" aria-hidden="true" />
              <div className="hero-trust-metric">
                <strong>{specialisations.length > 0 ? specialisations.length : "Multi"}</strong>
                <span>Medical Departments</span>
              </div>
              <div className="hero-trust-sep" aria-hidden="true" />
              <div className="hero-trust-metric">
                <strong>Physical &amp; Online</strong>
                <span>Channelling Modes</span>
              </div>
            </div>
          </div>

          {/* HERO RIGHT INTERACTIVE CLINICAL VISUAL */}
          <div className="hero-right" aria-hidden="true">
            <div className="hero-showcase-stack">
              <div className="showcase-main-card">
                <div className="showcase-card-top">
                  <span className="showcase-live-badge">
                    <span className="live-pulse-dot" />
                    Live Clinic Desk
                  </span>
                  <span className="showcase-hospital-tag">Colombo · GMT+5:30</span>
                </div>

                <div className="showcase-doctor-preview">
                  <div className="showcase-avatar-ring">
                    <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
                      <path d="M4.8 2.3A.3.3 0 1 0 5 2H4a2 2 0 0 0-2 2v5a6 6 0 0 0 6 6v0a6 6 0 0 0 6-6V4a2 2 0 0 0-2-2h-1a.2.2 0 1 0 .3.3" />
                      <path d="M8 15v1a6 6 0 0 0 6 6v0a6 6 0 0 0 6-6v-4" />
                      <circle cx="20" cy="10" r="2" />
                    </svg>
                  </div>
                  <div>
                    <strong>Instant Specialist Channeling</strong>
                    <span>Real-time token numbers &amp; queue status</span>
                  </div>
                </div>

                <div className="showcase-slot-rows">
                  <div className="showcase-slot-row">
                    <div>
                      <span className="showcase-slot-title">In-Clinic Consultation</span>
                      <small>Assigned hospital rooms · Walk-in check-in</small>
                    </div>
                    <span className="showcase-pill showcase-pill-blue">Physical</span>
                  </div>
                  <div className="showcase-slot-row">
                    <div>
                      <span className="showcase-slot-title">Online Consultation</span>
                      <small>Encrypted private chat &amp; digital Rx</small>
                    </div>
                    <span className="showcase-pill showcase-pill-purple">Online</span>
                  </div>
                  <div className="showcase-slot-row">
                    <div>
                      <span className="showcase-slot-title">Live Queue Tracking</span>
                      <small>Know exactly when your token is called</small>
                    </div>
                    <span className="showcase-pill showcase-pill-green">Real-Time</span>
                  </div>
                </div>
              </div>

              <div className="showcase-floating-badge showcase-float-top">
                <span className="float-icon float-icon-green">✓</span>
                <div>
                  <strong>SLMC Verified</strong>
                  <small>Active Specialists Only</small>
                </div>
              </div>

              <div className="showcase-floating-badge showcase-float-bottom">
                <span className="float-icon float-icon-blue">
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round">
                    <polyline points="22 12 18 12 15 21 9 3 6 12 2 12" />
                  </svg>
                </span>
                <div>
                  <strong>Zero Overbooking</strong>
                  <small>Atomic Slot Reservation</small>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* BROWSE BY SPECIALTY / DEPARTMENT */}
      {specialisations.length > 0 && (
        <section id="specialties" className="landing-section specialties-section" data-reveal aria-labelledby="specialties-heading">
          <div className="landing-container">
            <div className="section-heading-block section-heading-row">
              <div>
                <span className="section-eyebrow">CLINICAL DEPARTMENTS</span>
                <h2 id="specialties-heading">Browse by Medical Specialisation</h2>
                <p>Select a department to immediately view its specialists and upcoming session times.</p>
              </div>
              {sharedFilters.specialisation && (
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => handleSelectSpecialtyTile(sharedFilters.specialisation)}
                >
                  Clear Department Filter
                </button>
              )}
            </div>

            <div className="specialties-grid">
              {specialisations.map((spec) => {
                const isSelected = sharedFilters.specialisation === String(spec.id);
                return (
                  <button
                    key={spec.id}
                    type="button"
                    className={`specialty-tile${isSelected ? " specialty-tile-active" : ""}`}
                    aria-pressed={isSelected}
                    onClick={() => handleSelectSpecialtyTile(String(spec.id))}
                  >
                    <span className="specialty-tile-icon" aria-hidden="true">
                      {getSpecialtyIcon(spec.name)}
                    </span>
                    <span className="specialty-tile-body">
                      <strong>{spec.name}</strong>
                      <small>{spec.description || "View consultants & sessions"}</small>
                    </span>
                    <span className="specialty-tile-arrow" aria-hidden="true">→</span>
                  </button>
                );
              })}
            </div>
          </div>
        </section>
      )}

      {/* MAIN INTERACTIVE DOCTOR & SESSION DISCOVERY */}
      <DoctorSearchSection
        specialisations={specialisations}
        controlledFilters={sharedFilters}
        onControlledFiltersChange={setSharedFilters}
        onResultsLoaded={handleInitialResultsLoaded}
      />

      {/* HOW IT WORKS - 3 STEP JOURNEY */}
      <section id="how-it-works" className="landing-section steps-section" data-reveal aria-labelledby="steps-heading">
        <div className="landing-container">
          <div className="section-heading-block section-heading-center">
            <span className="section-eyebrow">SIMPLE 3-STEP EXPERIENCE</span>
            <h2 id="steps-heading">Hospital Appointments Made Effortless</h2>
            <p>
              From verifying your doctor&apos;s schedule to stepping into the consultation room — clear at every step.
            </p>
          </div>

          <div className="steps-grid">
            {BOOKING_STEPS.map((step) => (
              <article key={step.number} className="step-card">
                <span className="step-number">{step.number}</span>
                <h3>{step.title}</h3>
                <p>{step.description}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* TRUST PILLARS & VERIFIED PATIENT REVIEWS */}
      <div data-reveal>
        <PublicFeedbackSection />
      </div>

      {/* HOSPITAL & CLINIC NOTICES */}
      <div data-reveal>
        <PublicNoticesSection />
      </div>

      {/* BOTTOM CONVERSION CTA */}
      <section className="landing-section cta-banner-section" data-reveal aria-labelledby="cta-heading">
        <div className="landing-container">
          <div className="cta-banner-card">
            <div className="cta-banner-content">
              <span className="cta-eyebrow">START YOUR CARE JOURNEY</span>
              <h2 id="cta-heading">Ready to reserve your appointment number?</h2>
              <p>
                Create your free MediChannel patient account in under a minute to book sessions,
                receive live delay or queue alerts, and keep your visit summaries organized.
              </p>
            </div>
            <div className="cta-banner-actions">
              <Link href="/register" className="cta-btn-white">
                Create Free Account
              </Link>
              <Link href="/login" className="cta-btn-outline">
                Patient Sign In
              </Link>
            </div>
          </div>
        </div>
      </section>

      {heroModalSessionId !== null && (
        <SessionDetailModal
          key={heroModalSessionId}
          sessionId={heroModalSessionId}
          onClose={() => setHeroModalSessionId(null)}
        />
      )}
    </div>
  );
}
