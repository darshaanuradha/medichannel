"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import SessionDetailModal from "@/components/public/SessionDetailModal";
import { apiGet } from "@/lib/api";
import { subscribePublicSessionAvailability } from "@/lib/realtime-client";
import {
  formatFeeLkr,
  formatFriendlySessionDate,
  formatRoomLabel,
  formatSessionTime,
  getColomboIsoDate,
  getDoctorInitials,
  shiftIsoDate,
} from "@/lib/public-discovery";
import type {
  DoctorSearchFilters,
  PublicDoctorDiscoveryItem,
  PublicDoctorSearchResponse,
  PublicSpecialisation,
} from "@/lib/public-discovery";

export const DEFAULT_DOCTOR_FILTERS: DoctorSearchFilters = {
  name: "",
  specialisation: "",
  date: "",
  sessionType: "",
  sort: "name_asc",
  page: 0,
  size: 6,
};

interface DoctorSearchSectionProps {
  specialisations?: PublicSpecialisation[];
  controlledFilters?: DoctorSearchFilters;
  onControlledFiltersChange?: (next: DoctorSearchFilters) => void;
  onResultsLoaded?: (response: PublicDoctorSearchResponse) => void;
}

function getDoctorAvailabilityBadge(
  doctor: PublicDoctorDiscoveryItem,
  todayColombo: string,
  tomorrowColombo: string,
): {
  label: string;
  tone: "today" | "upcoming" | "full" | "none";
} {
  if (doctor.sessions.length === 0) {
    return { label: "No upcoming sessions", tone: "none" };
  }
  const openSessions = doctor.sessions.filter((s) => s.bookingOpen && s.numbersRemaining > 0);
  if (openSessions.length === 0) {
    return { label: "Sessions full / closed", tone: "full" };
  }
  if (todayColombo) {
    const todaySession = openSessions.find((s) => s.sessionDate === todayColombo);
    if (todaySession) {
      const totalTodaySlots = openSessions
        .filter((s) => s.sessionDate === todayColombo)
        .reduce((sum, s) => sum + s.numbersRemaining, 0);
      return {
        label: `Available Today · ${totalTodaySlots} slot${totalTodaySlots === 1 ? "" : "s"}`,
        tone: "today",
      };
    }
  }
  const nextSession = openSessions[0];
  if (tomorrowColombo && nextSession.sessionDate === tomorrowColombo) {
    return {
      label: `Tomorrow · ${formatSessionTime(nextSession.startTime)}`,
      tone: "upcoming",
    };
  }
  const friendly = formatFriendlySessionDate(nextSession.sessionDate, todayColombo);
  return {
    label: `Next: ${friendly.label}`,
    tone: "upcoming",
  };
}

export default function DoctorSearchSection({
  specialisations: externalSpecialisations,
  controlledFilters,
  onControlledFiltersChange,
  onResultsLoaded,
}: DoctorSearchSectionProps) {
  const [internalFilters, setInternalFilters] = useState<DoctorSearchFilters>(
    DEFAULT_DOCTOR_FILTERS,
  );
  const filters = controlledFilters ?? internalFilters;

  // Separate immediate text input state for responsive typing + debounced search.
  const [nameInput, setNameInput] = useState(filters.name);
  const [prevSyncedName, setPrevSyncedName] = useState(filters.name);
  if (filters.name !== prevSyncedName) {
    setPrevSyncedName(filters.name);
    setNameInput(filters.name);
  }

  const [fetchedSpecialisations, setFetchedSpecialisations] = useState<PublicSpecialisation[]>([]);
  const specialisations =
    externalSpecialisations && externalSpecialisations.length > 0
      ? externalSpecialisations
      : fetchedSpecialisations;

  const [onlyOpenSlots, setOnlyOpenSlots] = useState(false);
  const [expandedDoctorIds, setExpandedDoctorIds] = useState<Record<number, boolean>>({});
  const [results, setResults] = useState<PublicDoctorSearchResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadNonce, setReloadNonce] = useState(0);
  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
  const debounceTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const [todayColombo, setTodayColombo] = useState("");
  const tomorrowColombo = todayColombo ? shiftIsoDate(todayColombo, 1) : "";

  useEffect(() => {
    const frame = window.requestAnimationFrame(() => {
      setTodayColombo(getColomboIsoDate(0));
    });
    return () => window.cancelAnimationFrame(frame);
  }, []);

  function applyFilters(next: DoctorSearchFilters) {
    setLoading(true);
    setError("");
    if (onControlledFiltersChange) {
      onControlledFiltersChange(next);
    } else {
      setInternalFilters(next);
    }
  }

  useEffect(() => {
    if (externalSpecialisations && externalSpecialisations.length > 0) {
      return;
    }
    let cancelled = false;

    async function fetchSpecialisations() {
      try {
        const data = await apiGet<PublicSpecialisation[]>("/public/specialisations");
        if (!cancelled) {
          setFetchedSpecialisations(data);
        }
      } catch {
        // Keep search functional even if specialisations dropdown fails to load.
      }
    }

    void fetchSpecialisations();
    return () => {
      cancelled = true;
    };
  }, [externalSpecialisations]);

  useEffect(() => {
    return () => {
      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }
    };
  }, []);

  useEffect(() => {
    let cancelled = false;

    async function fetchDoctors() {
      const query = new URLSearchParams();
      if (filters.name.trim()) {
        query.set("name", filters.name.trim());
      }
      if (filters.specialisation) {
        query.set("specialisation", filters.specialisation);
      }
      if (filters.date) {
        query.set("date", filters.date);
      }
      if (filters.sessionType) {
        query.set("sessionType", filters.sessionType);
      }
      query.set("sort", filters.sort);
      query.set("page", String(filters.page));
      query.set("size", String(filters.size));

      try {
        const data = await apiGet<PublicDoctorSearchResponse>(
          `/public/doctors?${query.toString()}`,
        );
        if (!cancelled) {
          setResults(data);
          setError("");
          onResultsLoaded?.(data);
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load doctors and sessions right now.",
          );
          setResults(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void fetchDoctors();
    return () => {
      cancelled = true;
    };
  }, [filters, onResultsLoaded, reloadNonce]);

  const visibleSessionIdsKey = Array.from(
    new Set((results?.items ?? []).flatMap((doctor) => doctor.sessions.map((s) => s.id))),
  )
    .sort((a, b) => a - b)
    .join(",");

  useEffect(() => {
    if (!visibleSessionIdsKey) {
      return;
    }
    const sessionIds = visibleSessionIdsKey.split(",").map(Number);
    const cleanups = sessionIds.map((sessionId) =>
      subscribePublicSessionAvailability(sessionId, (payload) => {
        setResults((prev) => {
          if (!prev) return prev;
          return {
            ...prev,
            items: prev.items.map((doctor) => ({
              ...doctor,
              sessions: doctor.sessions.map((session) =>
                session.id === payload.sessionId
                  ? {
                    ...session,
                    status: payload.sessionStatus,
                    maxPatients: payload.maxPatients,
                    numbersRemaining: payload.remainingSlots,
                    bookingOpen:
                      payload.remainingSlots > 0
                      && (payload.sessionStatus === "OPEN" || payload.sessionStatus === "SCHEDULED")
                      && session.bookingOpen,
                  }
                  : session,
              ),
            })),
          };
        });
      }),
    );
    return () => {
      cleanups.forEach((cleanup) => cleanup());
    };
  }, [visibleSessionIdsKey]);

  function handleNameChange(value: string) {
    setNameInput(value);
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    debounceTimerRef.current = setTimeout(() => {
      applyFilters({ ...filters, name: value, page: 0 });
    }, 300);
  }

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    applyFilters({ ...filters, name: nameInput, page: 0 });
  }

  function handleResetFilters() {
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    setNameInput("");
    setOnlyOpenSlots(false);
    applyFilters(DEFAULT_DOCTOR_FILTERS);
  }

  function handlePageChange(nextPage: number) {
    applyFilters({ ...filters, page: nextPage });
  }

  function handleRetry() {
    setLoading(true);
    setError("");
    setReloadNonce((current) => current + 1);
  }

  const displayedDoctors = useMemo(() => {
    const items = results?.items ?? [];
    if (!onlyOpenSlots) {
      return items;
    }
    return items.filter((doctor) =>
      doctor.sessions.some((session) => session.bookingOpen && session.numbersRemaining > 0),
    );
  }, [onlyOpenSlots, results]);

  const activeSpecialisationName = useMemo(() => {
    if (!filters.specialisation) return "";
    const match = specialisations.find((spec) => String(spec.id) === filters.specialisation);
    return match ? match.name : filters.specialisation;
  }, [filters.specialisation, specialisations]);

  const hasActiveFilters = Boolean(
    filters.name.trim()
    || filters.specialisation
    || filters.date
    || filters.sessionType
    || onlyOpenSlots,
  );

  return (
    <section id="find-doctors" className="landing-section discovery-section-shell" aria-labelledby="discovery-heading">
      <div className="landing-container">
        <div className="section-heading-block section-heading-row">
          <div>
            <span className="section-eyebrow">LIVE CONSULTANT DIRECTORY</span>
            <h2 id="discovery-heading">Find Your Doctor &amp; Available Sessions</h2>
            <p>
              Search by doctor name, SLMC number, or specialty — every filter updates immediately with live remaining slots.
            </p>
          </div>
          <div className="live-indicator-pill" aria-label="Live slot updates enabled">
            <span className="live-pulse-dot" aria-hidden="true" />
            Live Slot Availability
          </div>
        </div>

        <form className="discovery-filter-panel" onSubmit={handleSearchSubmit}>
          <div className="discovery-filter-row-main">
            <div className="discovery-filter-field discovery-filter-search">
              <label htmlFor="search-doctor-name">Doctor, Specialty, or SLMC</label>
              <div className="search-input-wrap">
                <span className="search-input-icon" aria-hidden="true">
                  <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round">
                    <circle cx="11" cy="11" r="8" />
                    <path d="m21 21-4.35-4.35" />
                  </svg>
                </span>
                <input
                  id="search-doctor-name"
                  name="name"
                  type="text"
                  placeholder="Try Dr. Perera, Cardiology, or SLMC..."
                  maxLength={100}
                  value={nameInput}
                  onChange={(event) => handleNameChange(event.target.value)}
                />
                {nameInput && (
                  <button
                    type="button"
                    className="search-input-clear"
                    aria-label="Clear doctor search"
                    onClick={() => {
                      if (debounceTimerRef.current) clearTimeout(debounceTimerRef.current);
                      setNameInput("");
                      applyFilters({ ...filters, name: "", page: 0 });
                    }}
                  >
                    ✕
                  </button>
                )}
              </div>
            </div>

            <div className="discovery-filter-field">
              <label htmlFor="search-specialisation">Specialisation</label>
              <select
                id="search-specialisation"
                name="specialisation"
                value={filters.specialisation}
                onChange={(event) =>
                  applyFilters({
                    ...filters,
                    name: nameInput,
                    specialisation: event.target.value,
                    page: 0,
                  })
                }
              >
                <option value="">All Specialisations</option>
                {specialisations.map((spec) => (
                  <option key={spec.id} value={String(spec.id)}>
                    {spec.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="discovery-filter-field">
              <label htmlFor="search-date">Session Date</label>
              <input
                id="search-date"
                name="date"
                type="date"
                min={todayColombo || undefined}
                value={filters.date}
                onChange={(event) =>
                  applyFilters({
                    ...filters,
                    name: nameInput,
                    date: event.target.value,
                    page: 0,
                  })
                }
              />
            </div>

            <div className="discovery-filter-field">
              <label htmlFor="search-sort">Sort By</label>
              <select
                id="search-sort"
                name="sort"
                value={filters.sort}
                onChange={(event) =>
                  applyFilters({
                    ...filters,
                    name: nameInput,
                    sort: event.target.value as DoctorSearchFilters["sort"],
                    page: 0,
                  })
                }
              >
                <option value="name_asc">Name (A–Z)</option>
                <option value="name_desc">Name (Z–A)</option>
                <option value="fee_asc">Fee (Low to High)</option>
                <option value="fee_desc">Fee (High to Low)</option>
              </select>
            </div>

            <div className="discovery-filter-submit-wrap">
              <button type="submit" className="primary-button discovery-search-btn">
                Search
              </button>
            </div>
          </div>

          <div className="discovery-filter-row-quick">
            <div className="quick-filter-group" role="group" aria-label="Consultation mode">
              <span className="quick-filter-label">Mode:</span>
              <div className="segmented-control">
                {[
                  { value: "" as const, label: "All Modes" },
                  { value: "PHYSICAL" as const, label: "In-Clinic" },
                  { value: "ONLINE" as const, label: "Online Video" },
                ].map((option) => (
                  <button
                    key={option.label}
                    type="button"
                    className={`segmented-btn${filters.sessionType === option.value ? " segmented-btn-active" : ""}`}
                    aria-pressed={filters.sessionType === option.value}
                    onClick={() =>
                      applyFilters({
                        ...filters,
                        name: nameInput,
                        sessionType: option.value,
                        page: 0,
                      })
                    }
                  >
                    {option.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="quick-filter-group" role="group" aria-label="Quick date filter">
              <span className="quick-filter-label">When:</span>
              <div className="quick-date-pills">
                <button
                  type="button"
                  className={`quick-pill${filters.date === "" ? " quick-pill-active" : ""}`}
                  onClick={() => applyFilters({ ...filters, name: nameInput, date: "", page: 0 })}
                >
                  Any Date
                </button>
                <button
                  type="button"
                  className={`quick-pill${todayColombo !== "" && filters.date === todayColombo ? " quick-pill-active" : ""}`}
                  onClick={() => {
                    const targetDate = todayColombo || getColomboIsoDate(0);
                    applyFilters({ ...filters, name: nameInput, date: targetDate, page: 0 });
                  }}
                >
                  Today
                </button>
                <button
                  type="button"
                  className={`quick-pill${tomorrowColombo !== "" && filters.date === tomorrowColombo ? " quick-pill-active" : ""}`}
                  onClick={() => {
                    const targetDate = tomorrowColombo || getColomboIsoDate(1);
                    applyFilters({ ...filters, name: nameInput, date: targetDate, page: 0 });
                  }}
                >
                  Tomorrow
                </button>
              </div>
            </div>

            <div className="quick-filter-group quick-filter-group-end">
              <button
                type="button"
                className={`quick-toggle-pill${onlyOpenSlots ? " quick-toggle-pill-active" : ""}`}
                aria-pressed={onlyOpenSlots}
                onClick={() => setOnlyOpenSlots((current) => !current)}
              >
                <span className="toggle-check-dot" aria-hidden="true" />
                Open Slots Only
              </button>
            </div>
          </div>

          {hasActiveFilters && (
            <div className="active-filters-bar" aria-label="Active search filters">
              <span className="active-filters-title">Active filters:</span>
              {filters.name.trim() && (
                <button
                  type="button"
                  className="active-filter-chip"
                  onClick={() => {
                    setNameInput("");
                    applyFilters({ ...filters, name: "", page: 0 });
                  }}
                >
                  Search: &ldquo;{filters.name.trim()}&rdquo; <span aria-hidden="true">×</span>
                </button>
              )}
              {filters.specialisation && (
                <button
                  type="button"
                  className="active-filter-chip"
                  onClick={() => applyFilters({ ...filters, specialisation: "", page: 0 })}
                >
                  {activeSpecialisationName} <span aria-hidden="true">×</span>
                </button>
              )}
              {filters.date && (
                <button
                  type="button"
                  className="active-filter-chip"
                  onClick={() => applyFilters({ ...filters, date: "", page: 0 })}
                >
                  Date: {formatFriendlySessionDate(filters.date, todayColombo).label}{" "}
                  <span aria-hidden="true">×</span>
                </button>
              )}
              {filters.sessionType && (
                <button
                  type="button"
                  className="active-filter-chip"
                  onClick={() => applyFilters({ ...filters, sessionType: "", page: 0 })}
                >
                  {filters.sessionType === "ONLINE" ? "Online Video" : "In-Clinic"}{" "}
                  <span aria-hidden="true">×</span>
                </button>
              )}
              {onlyOpenSlots && (
                <button
                  type="button"
                  className="active-filter-chip"
                  onClick={() => setOnlyOpenSlots(false)}
                >
                  Open Slots Only <span aria-hidden="true">×</span>
                </button>
              )}
              <button
                type="button"
                className="active-filters-reset"
                onClick={handleResetFilters}
              >
                Reset all
              </button>
            </div>
          )}
        </form>

        {loading ? (
          <div className="doctor-grid" role="status" aria-label="Searching available doctors">
            {[1, 2, 3, 4].map((skeleton) => (
              <div key={skeleton} className="doctor-card skeleton-card">
                <div className="skeleton-header-row">
                  <div className="skeleton-avatar" />
                  <div className="skeleton-col">
                    <div className="skeleton-line skeleton-w-60" />
                    <div className="skeleton-line skeleton-w-40" />
                  </div>
                </div>
                <div className="skeleton-line skeleton-w-100" />
                <div className="skeleton-box" />
              </div>
            ))}
          </div>
        ) : error ? (
          <div className="discovery-state-card" role="alert">
            <div className="empty-state-icon empty-state-icon-error" aria-hidden="true">!</div>
            <h3>Unable to load specialists right now</h3>
            <p className="auth-error">{error}</p>
            <button type="button" className="primary-button" onClick={handleRetry}>
              Try Again
            </button>
          </div>
        ) : results && displayedDoctors.length > 0 ? (
          <>
            <div className="discovery-results-bar">
              <p className="discovery-count" role="status">
                Showing <strong>{displayedDoctors.length}</strong> of{" "}
                <strong>{onlyOpenSlots ? displayedDoctors.length : results.totalItems}</strong>{" "}
                matching specialist{(onlyOpenSlots ? displayedDoctors.length : results.totalItems) === 1 ? "" : "s"}
              </p>
              <span className="discovery-timezone-note">All times shown in Sri Lanka Time (Asia/Colombo)</span>
            </div>

            <div className="doctor-grid">
              {displayedDoctors.map((doctor) => {
                const availability = getDoctorAvailabilityBadge(
                  doctor,
                  todayColombo,
                  tomorrowColombo,
                );
                const isExpanded = Boolean(expandedDoctorIds[doctor.id]);
                const visibleSessions = isExpanded
                  ? doctor.sessions
                  : doctor.sessions.slice(0, 2);
                const hiddenCount = Math.max(0, doctor.sessions.length - visibleSessions.length);

                return (
                  <article key={doctor.id} className="doctor-card doctor-card-modern">
                    <div className="doctor-card-top">
                      <div className="doctor-identity">
                        <div className="doctor-avatar" aria-hidden="true">
                          {getDoctorInitials(doctor.displayName)}
                        </div>
                        <div className="doctor-title-col">
                          <div className="doctor-name-row">
                            <h3>{doctor.displayName}</h3>
                            <span className="verified-slmc-tick" title={`SLMC Registered: ${doctor.slmcNumber}`}>
                              <svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                                <path d="M9 12.75 11.25 15 15 9.75M21 12c0 1.268-.63 2.39-1.593 3.068a3.745 3.745 0 0 1-1.043 3.296 3.745 3.745 0 0 1-3.296 1.043A3.745 3.745 0 0 1 12 21c-1.268 0-2.39-.63-3.068-1.593a3.746 3.746 0 0 1-3.296-1.043 3.745 3.745 0 0 1-1.043-3.296A3.745 3.745 0 0 1 3 12c0-1.268.63-2.39 1.593-3.068a3.745 3.745 0 0 1 1.043-3.296 3.746 3.746 0 0 1 3.296-1.043A3.746 3.746 0 0 1 12 3c1.268 0 2.39.63 3.068 1.593a3.746 3.746 0 0 1 3.296 1.043 3.746 3.746 0 0 1 1.043 3.296A3.745 3.745 0 0 1 21 12Z" />
                              </svg>
                            </span>
                          </div>
                          <p className="doctor-meta">
                            {doctor.qualifications || "Consultant"} · SLMC {doctor.slmcNumber}
                          </p>
                        </div>
                      </div>
                      <span className={`doctor-avail-pill doctor-avail-${availability.tone}`}>
                        {availability.tone === "today" && <span className="avail-dot" aria-hidden="true" />}
                        {availability.label}
                      </span>
                    </div>

                    <div className="doctor-meta-strip">
                      <span className="spec-badge">{doctor.specialisationName}</span>
                      <span className="doctor-fee-pill">
                        Standard Fee <strong>{formatFeeLkr(doctor.consultationFee)}</strong>
                      </span>
                    </div>

                    {doctor.bio && <p className="doctor-bio">{doctor.bio}</p>}

                    <div className="doctor-sessions">
                      <div className="doctor-sessions-head">
                        <h4>Upcoming Channelling Sessions</h4>
                        {doctor.sessions.length > 0 && (
                          <span className="session-count-tag">
                            {doctor.sessions.length} scheduled
                          </span>
                        )}
                      </div>

                      {doctor.sessions.length === 0 ? (
                        <div className="session-empty-box">
                          <p className="discovery-status">
                            No upcoming sessions scheduled yet for this filter.
                          </p>
                        </div>
                      ) : (
                        <>
                          <ul className="session-list">
                            {visibleSessions.map((session) => {
                              const dateInfo = formatFriendlySessionDate(
                                session.sessionDate,
                                todayColombo,
                              );
                              const remainingPct =
                                session.maxPatients > 0
                                  ? Math.max(
                                    0,
                                    Math.min(
                                      100,
                                      Math.round((session.numbersRemaining / session.maxPatients) * 100),
                                    ),
                                  )
                                  : 0;
                              const barTone =
                                session.numbersRemaining === 0
                                  ? "full"
                                  : session.numbersRemaining <= 3
                                    ? "low"
                                    : "open";

                              return (
                                <li key={session.id} className="session-item session-item-modern">
                                  <div className="session-item-top">
                                    <div className="session-date-group">
                                      {dateInfo.relativeTag && (
                                        <span className={`relative-day-tag relative-${dateInfo.relativeTag.toLowerCase()}`}>
                                          {dateInfo.relativeTag}
                                        </span>
                                      )}
                                      <span className="session-date">
                                        {dateInfo.label} · {formatSessionTime(session.startTime)} –{" "}
                                        {formatSessionTime(session.endTime)}
                                      </span>
                                    </div>
                                    <span
                                      className={
                                        session.sessionType === "ONLINE"
                                          ? "type-badge type-online"
                                          : "type-badge type-physical"
                                      }
                                    >
                                      {session.sessionType === "ONLINE" ? "Online" : "In-Clinic"}
                                    </span>
                                  </div>

                                  <div className="session-item-meta">
                                    <strong>{formatFeeLkr(session.fee)}</strong>
                                    {session.sessionType === "PHYSICAL" && session.roomNumber && (
                                      <span>{formatRoomLabel(session.roomNumber)}</span>
                                    )}
                                    <span
                                      className={
                                        session.numbersRemaining === 0
                                          ? "availability-badge availability-full"
                                          : session.numbersRemaining <= 3
                                            ? "availability-badge availability-low"
                                            : "availability-badge availability-open"
                                      }
                                    >
                                      {session.numbersRemaining} of {session.maxPatients} slot
                                      {session.numbersRemaining === 1 ? "" : "s"} left
                                    </span>
                                  </div>

                                  <div className="slot-bar-track slot-bar-track-sm" aria-hidden="true">
                                    <div
                                      className={`slot-bar-fill slot-bar-${barTone}`}
                                      style={{ width: `${remainingPct}%` }}
                                    />
                                  </div>

                                  <div className="session-item-footer">
                                    <span className="session-status-text">
                                      {session.bookingOpen
                                        ? "Booking open"
                                        : session.numbersRemaining === 0
                                          ? "Session full"
                                          : `${session.status} · Booking closed`}
                                    </span>
                                    <button
                                      type="button"
                                      className={`session-action-btn${session.bookingOpen ? " session-action-btn-open" : ""}`}
                                      onClick={() => setSelectedSessionId(session.id)}
                                    >
                                      {session.bookingOpen ? "Book / Details" : "View Details"}
                                      <span aria-hidden="true">→</span>
                                    </button>
                                  </div>
                                </li>
                              );
                            })}
                          </ul>

                          {doctor.sessions.length > 2 && (
                            <button
                              type="button"
                              className="expand-sessions-btn"
                              onClick={() =>
                                setExpandedDoctorIds((prev) => ({
                                  ...prev,
                                  [doctor.id]: !prev[doctor.id],
                                }))
                              }
                            >
                              {isExpanded
                                ? "Show fewer sessions"
                                : `Show ${hiddenCount} more upcoming session${hiddenCount === 1 ? "" : "s"}`}
                            </button>
                          )}
                        </>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>

            {results.totalPages > 1 && (
              <nav className="discovery-pagination" aria-label="Doctor search pages">
                <button
                  type="button"
                  className="secondary-button"
                  disabled={!results.hasPrevious}
                  onClick={() => handlePageChange(results.page - 1)}
                >
                  ← Previous
                </button>
                <span className="pagination-label">
                  Page <strong>{results.page + 1}</strong> of {results.totalPages}
                </span>
                <button
                  type="button"
                  className="secondary-button"
                  disabled={!results.hasNext}
                  onClick={() => handlePageChange(results.page + 1)}
                >
                  Next →
                </button>
              </nav>
            )}
          </>
        ) : (
          <div className="discovery-state-card empty-doctors-card" role="status">
            <div className="empty-state-icon" aria-hidden="true">
              <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="11" cy="11" r="8" />
                <path d="m21 21-4.35-4.35" />
                <path d="M8 11h6" />
              </svg>
            </div>
            <h3>No matching doctors or sessions found</h3>
            <p className="discovery-status">
              {filters.name.trim()
                ? `We couldn't find an active specialist matching "${filters.name.trim()}" with the current filters.`
                : "No scheduled sessions match your selected date, department, or consultation mode."}
            </p>
            <div className="empty-state-actions">
              <button type="button" className="primary-button" onClick={handleResetFilters}>
                Show All Doctors
              </button>
              {filters.date && (
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => applyFilters({ ...filters, date: "", page: 0 })}
                >
                  Check Any Date
                </button>
              )}
            </div>
          </div>
        )}

        {selectedSessionId !== null && (
          <SessionDetailModal
            key={selectedSessionId}
            sessionId={selectedSessionId}
            onClose={() => setSelectedSessionId(null)}
          />
        )}
      </div>
    </section>
  );
}
