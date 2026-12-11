"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import AppIcon from "@/components/common/AppIcon";
import DoctorSearchSection, {
  DEFAULT_DOCTOR_FILTERS,
} from "@/components/public/DoctorSearchSection";
import PublicFeedbackSection from "@/components/public/PublicFeedbackSection";
import PublicNoticesSection from "@/components/public/PublicNoticesSection";
import SessionDetailModal from "@/components/public/SessionDetailModal";
import { apiGet } from "@/lib/api";
import { subscribePublicSessionAvailability } from "@/lib/realtime-client";
import {
  formatDoctorDisplayName,
  formatFriendlySessionDate,
  formatRoomLabel,
  formatSessionTime,
  getColomboIsoDate,
} from "@/lib/public-discovery";
import type {
  DoctorSearchFilters,
  PublicDoctorDiscoveryItem,
  PublicDoctorSearchResponse,
  PublicSessionSummary,
  PublicSpecialisation,
} from "@/lib/public-discovery";

interface LiveBoardEntry {
  session: PublicSessionSummary;
  doctorName: string;
  specialisationName: string;
}

export default function PublicLandingExperience() {
  const [specialisations, setSpecialisations] = useState<PublicSpecialisation[]>([]);
  const [sharedFilters, setSharedFilters] = useState<DoctorSearchFilters>(DEFAULT_DOCTOR_FILTERS);

  // Instant doctor check state (above the fold)
  const [heroQuery, setHeroQuery] = useState("");
  const [heroSpec, setHeroSpec] = useState("");
  const [heroDate, setHeroDate] = useState("");
  const [quickMatches, setQuickMatches] = useState<PublicDoctorDiscoveryItem[]>([]);
  const [quickCheckOpen, setQuickCheckOpen] = useState(false);
  const [quickChecking, setQuickChecking] = useState(false);
  const [quickTotal, setQuickTotal] = useState(0);
  const [heroModalSessionId, setHeroModalSessionId] = useState<number | null>(null);

  // Real data derived from initial /public/doctors load
  const [liveSchedule, setLiveSchedule] = useState<LiveBoardEntry[]>([]);
  const [clinicSummary, setClinicSummary] = useState({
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

  const handleInitialResultsLoaded = useCallback((response: PublicDoctorSearchResponse) => {
    const entries: LiveBoardEntry[] = [];
    let openCount = 0;

    for (const doctor of response.items) {
      for (const session of doctor.sessions) {
        if (session.bookingOpen) {
          openCount += 1;
          entries.push({
            session,
            doctorName: formatDoctorDisplayName(doctor.displayName),
            specialisationName: doctor.specialisationName,
          });
        }
      }
    }

    entries.sort((a, b) => {
      const dateCmp = a.session.sessionDate.localeCompare(b.session.sessionDate);
      if (dateCmp !== 0) return dateCmp;
      return a.session.startTime.localeCompare(b.session.startTime);
    });

    setClinicSummary((prev) => {
      if (prev.loaded) return prev;
      return {
        doctorsCount: response.totalItems,
        openSessionsCount: openCount,
        loaded: true,
      };
    });

    setLiveSchedule((prev) => (prev.length > 0 ? prev : entries.slice(0, 4)));
  }, []);

  const liveBoardSessionIdsKey = liveSchedule
    .map((entry) => entry.session.id)
    .sort((a, b) => a - b)
    .join(",");

  useEffect(() => {
    if (!liveBoardSessionIdsKey) {
      return;
    }
    const cleanups = liveBoardSessionIdsKey.split(",").map((rawId) =>
      subscribePublicSessionAvailability(Number(rawId), (payload) => {
        setLiveSchedule((prev) =>
          prev.map((entry) =>
            entry.session.id === payload.sessionId
              ? {
                  ...entry,
                  session: {
                    ...entry.session,
                    status: payload.sessionStatus,
                    maxPatients: payload.maxPatients,
                    numbersRemaining: payload.remainingSlots,
                    bookingOpen:
                      payload.remainingSlots > 0
                      && (payload.sessionStatus === "OPEN" || payload.sessionStatus === "SCHEDULED")
                      && entry.session.bookingOpen,
                  },
                }
              : entry,
          ),
        );
      }),
    );
    return () => {
      cleanups.forEach((cleanup) => cleanup());
    };
  }, [liveBoardSessionIdsKey]);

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

  function handleSelectSpecialty(specId: string) {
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
      {/* HERO — Editorial Asymmetric Split + Live Clinic Schedule Board */}
      <section className="mc-hero" aria-labelledby="hero-headline">
        <div className="mc-container mc-hero-grid">
          <div>
            <p className="mc-eyebrow">
              <span className="mc-eyebrow-rule" aria-hidden="true" />
              Lanka Care Hospital · Colombo
            </p>

            <h1 id="hero-headline" className="mc-hero-title">
              Book the Right Doctor, <em>Without the Wait.</em>
            </h1>

            <p className="mc-hero-lead">
              Check instantly if your preferred specialist is available, compare in-clinic and
              online sessions with live remaining slots, and track your queue token in real time.
            </p>

            <div ref={heroSearchContainerRef} className="mc-search-wrap">
              <form
                className="mc-search-ledger"
                onSubmit={handleHeroSubmit}
                aria-label="Doctor availability search"
              >
                <div className="mc-search-cell">
                  <label htmlFor="hero-doctor-check">Doctor or SLMC</label>
                  <input
                    id="hero-doctor-check"
                    type="text"
                    placeholder="e.g. Dr. Perera or SLMC"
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

                <div className="mc-search-cell">
                  <label htmlFor="hero-specialty-select">Specialisation</label>
                  <select
                    id="hero-specialty-select"
                    value={heroSpec}
                    onChange={(event) => {
                      const val = event.target.value;
                      setHeroSpec(val);
                      runHeroQuickLookup(heroQuery, val);
                    }}
                  >
                    <option value="">All specialties</option>
                    {specialisations.map((spec) => (
                      <option key={spec.id} value={String(spec.id)}>
                        {spec.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="mc-search-cell">
                  <label htmlFor="hero-date-select">Preferred Date</label>
                  <input
                    id="hero-date-select"
                    type="date"
                    min={todayColombo || undefined}
                    value={heroDate}
                    onChange={(event) => setHeroDate(event.target.value)}
                  />
                </div>

                <button type="submit" className="mc-search-submit">
                  Check Availability
                </button>
              </form>

              {quickCheckOpen && (
                <div
                  className="mc-quick-popover"
                  role="region"
                  aria-label="Instant doctor availability results"
                >
                  <div className="mc-quick-head">
                    {quickChecking ? (
                      <span>Checking active hospital roster...</span>
                    ) : quickTotal > 0 ? (
                      <span>
                        <strong>{quickTotal}</strong> matching specialist
                        {quickTotal === 1 ? "" : "s"}
                      </span>
                    ) : (
                      <span>No specialist found for &ldquo;{heroQuery.trim()}&rdquo;</span>
                    )}
                    <button
                      type="button"
                      className="mc-quick-close"
                      onClick={() => setQuickCheckOpen(false)}
                    >
                      Close
                    </button>
                  </div>

                  {quickChecking ? (
                    <div className="mc-quick-empty">Searching live schedule...</div>
                  ) : quickMatches.length > 0 ? (
                    <ul className="mc-quick-list">
                      {quickMatches.map((doc) => {
                        const openSession = doc.sessions.find(
                          (s) => s.bookingOpen && s.numbersRemaining > 0,
                        );
                        const nextFriendly = openSession
                          ? formatFriendlySessionDate(openSession.sessionDate, todayColombo)
                          : null;
                        return (
                          <li key={doc.id} className="mc-quick-item">
                            <button
                              type="button"
                              className="mc-quick-doc-btn"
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
                              <strong>{formatDoctorDisplayName(doc.displayName)}</strong>
                              <small>
                                {doc.specialisationName} · SLMC {doc.slmcNumber}
                              </small>
                            </button>
                            {openSession ? (
                              <button
                                type="button"
                                className="mc-quick-slot-btn"
                                onClick={() => {
                                  setQuickCheckOpen(false);
                                  setHeroModalSessionId(openSession.id);
                                }}
                              >
                                {nextFriendly?.relativeTag ?? nextFriendly?.label} ·{" "}
                                {formatSessionTime(openSession.startTime)} ·{" "}
                                {openSession.numbersRemaining} left
                              </button>
                            ) : (
                              <span style={{ fontSize: "12px", color: "var(--muted)" }}>
                                No open slots
                              </span>
                            )}
                          </li>
                        );
                      })}
                    </ul>
                  ) : (
                    <div className="mc-quick-empty">
                      Try searching by surname, SLMC number, or browse clinical departments below.
                    </div>
                  )}
                </div>
              )}
            </div>

            {clinicSummary.loaded && (
              <div className="mc-hero-facts" aria-label="Hospital roster overview">
                <div className="mc-hero-fact">
                  <strong>{clinicSummary.doctorsCount}</strong>
                  <span>Active consultants on roster</span>
                </div>
                {specialisations.length > 0 && (
                  <div className="mc-hero-fact">
                    <strong>{specialisations.length}</strong>
                    <span>Clinical departments</span>
                  </div>
                )}
                <div className="mc-hero-fact">
                  <strong>In-Clinic &amp; Online</strong>
                  <span>Direct token booking</span>
                </div>
              </div>
            )}
          </div>

          {/* RIGHT COLUMN: Real-Time Hospital Schedule Board (real API sessions only) */}
          <aside className="mc-live-board" aria-label="Next open clinic sessions">
            <div className="mc-live-board-head">
              <h2>Next Open Sessions</h2>
              <span className="mc-live-tag">
                <span className="mc-live-dot" aria-hidden="true" />
                Live Roster
              </span>
            </div>

            {!clinicSummary.loaded ? (
              <div className="mc-sessions-empty" role="status">
                Loading live clinic schedule...
              </div>
            ) : liveSchedule.length === 0 ? (
              <div className="mc-sessions-empty">
                No sessions are currently open for booking. Browse the full directory below to
                check upcoming dates.
              </div>
            ) : (
              <ul className="mc-live-board-list">
                {liveSchedule.map(({ session, doctorName, specialisationName }) => {
                  const dateInfo = formatFriendlySessionDate(session.sessionDate, todayColombo);
                  const pct =
                    session.maxPatients > 0
                      ? Math.max(
                          0,
                          Math.min(
                            100,
                            Math.round((session.numbersRemaining / session.maxPatients) * 100),
                          ),
                        )
                      : 0;
                  const tone =
                    session.numbersRemaining === 0
                      ? "full"
                      : session.numbersRemaining <= 3
                        ? "low"
                        : "open";
                  return (
                    <li key={session.id}>
                      <button
                        type="button"
                        className="mc-live-board-row"
                        onClick={() => setHeroModalSessionId(session.id)}
                      >
                        <span>
                          <span className="mc-live-row-doc">{doctorName}</span>
                          <span className="mc-live-row-meta">
                            {specialisationName} · {dateInfo.relativeTag ?? dateInfo.label},{" "}
                            {formatSessionTime(session.startTime)}
                            {session.sessionType === "PHYSICAL" && session.roomNumber
                              ? ` · ${formatRoomLabel(session.roomNumber)}`
                              : ""}
                          </span>
                        </span>
                        <span className="mc-live-row-right">
                          <span
                            className={`mc-mode-tag ${
                              session.sessionType === "ONLINE"
                                ? "mc-mode-online"
                                : "mc-mode-physical"
                            }`}
                          >
                            {session.sessionType === "ONLINE" ? "Online" : "In-Clinic"}
                          </span>
                          <span className={`mc-slot-status mc-slot-${tone}`}>
                            <span className="mc-slot-label">
                              <span>
                                {session.numbersRemaining} / {session.maxPatients} left
                              </span>
                            </span>
                            <span className="mc-slot-meter" aria-hidden="true">
                              <span
                                className="mc-slot-meter-fill"
                                style={{ width: `${pct}%` }}
                              />
                            </span>
                          </span>
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}

            <div className="mc-live-board-foot">
              <span>Asia/Colombo clinic time</span>
              <button type="button" className="mc-text-link mc-inline-btn" onClick={scrollToDirectory}>
                <span>Browse full roster</span>
                <AppIcon name="arrow-right" size={14} />
              </button>
            </div>
          </aside>
        </div>
      </section>

      {/* ARCHITECTURAL DEPARTMENT INDEX */}
      {specialisations.length > 0 && (
        <section
          id="specialties"
          className="mc-section mc-section-paper"
          aria-labelledby="specialties-heading"
        >
          <div className="mc-container mc-dept-layout">
            <div>
              <p className="mc-eyebrow">
                <span className="mc-eyebrow-rule" aria-hidden="true" />
                Clinical Departments
              </p>
              <h2 id="specialties-heading" className="mc-section-title">
                Browse by Medical Specialisation
              </h2>
              <p className="mc-section-copy">
                Select a clinical department to filter active specialists and compare their
                in-clinic and online session schedules immediately.
              </p>
              {sharedFilters.specialisation && (
                <div style={{ marginTop: "20px" }}>
                  <button
                    type="button"
                    className="secondary-button"
                    onClick={() => handleSelectSpecialty(sharedFilters.specialisation)}
                  >
                    Clear Department Filter
                  </button>
                </div>
              )}
            </div>

            <div className="mc-dept-index">
              {specialisations.map((spec, index) => {
                const isSelected = sharedFilters.specialisation === String(spec.id);
                const idx = String(index + 1).padStart(2, "0");
                return (
                  <button
                    key={spec.id}
                    type="button"
                    className={`mc-dept-row${isSelected ? " mc-dept-row-active" : ""}`}
                    aria-pressed={isSelected}
                    onClick={() => handleSelectSpecialty(String(spec.id))}
                  >
                    <span className="mc-dept-num">{idx}</span>
                    <span>
                      <span className="mc-dept-name">{spec.name}</span>
                      <span className="mc-dept-desc">
                        {spec.description || "View available consultants and sessions"}
                      </span>
                    </span>
                    <span className="mc-dept-arrow" aria-hidden="true">
                      <AppIcon name="arrow-right" size={16} />
                    </span>
                  </button>
                );
              })}
            </div>
          </div>
        </section>
      )}

      {/* MAIN INTERACTIVE DOCTOR ROSTER & SESSION COMPARISON */}
      <DoctorSearchSection
        specialisations={specialisations}
        controlledFilters={sharedFilters}
        onControlledFiltersChange={setSharedFilters}
        onResultsLoaded={handleInitialResultsLoaded}
      />

      {/* PATIENT JOURNEY & MODERATED PATIENT EXPERIENCES */}
      <PublicFeedbackSection />

      {/* HOSPITAL & CLINIC NOTICES */}
      <PublicNoticesSection />

      {/* DIGNIFIED CLOSING BAND */}
      <section className="mc-closing-band" aria-labelledby="cta-heading">
        <div className="mc-container mc-closing-grid">
          <div>
            <p className="mc-eyebrow">
              <span className="mc-eyebrow-rule" aria-hidden="true" />
              Patient Account Access
            </p>
            <h2 id="cta-heading">Ready to reserve your appointment number?</h2>
            <p>
              Sign in or register once to book physical or online sessions, follow live queue
              progress, and keep consultation summaries in one place.
            </p>
          </div>
          <div className="mc-closing-actions">
            <Link href="/register" className="mc-btn-paper">
              Create Patient Account
            </Link>
            <Link href="/login" className="mc-btn-ghost-light">
              Sign In
            </Link>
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
