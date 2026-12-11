"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import AppIcon from "@/components/common/AppIcon";
import SessionDetailModal from "@/components/public/SessionDetailModal";
import { apiGet } from "@/lib/api";
import { subscribePublicSessionAvailability } from "@/lib/realtime-client";
import {
  formatDoctorDisplayName,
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
        // Keep search functional even if specialisations fail to load.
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
    }, 280);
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
    <section
      id="find-doctors"
      className="mc-section mc-section-stone"
      aria-labelledby="discovery-heading"
    >
      <div className="mc-container">
        <div className="mc-roster-head">
          <div>
            <p className="mc-eyebrow">
              <span className="mc-eyebrow-rule" aria-hidden="true" />
              Consultant Roster &amp; Schedule
            </p>
            <h2 id="discovery-heading" className="mc-section-title">
              Find Your Doctor &amp; Compare Sessions
            </h2>
            <p className="mc-section-copy">
              Compare consultant credentials, clinic rooms, online video availability, consultation
              fees, and live remaining appointment numbers side by side.
            </p>
          </div>
          <span className="mc-live-tag" aria-label="Live slot updates enabled">
            <span className="mc-live-dot" aria-hidden="true" />
            Live Slot Sync
          </span>
        </div>

        <form className="mc-roster-filter-bar" onSubmit={handleSearchSubmit}>
          <div className="mc-filter-fields">
            <div className="mc-field">
              <label htmlFor="search-doctor-name">Doctor, Specialty, or SLMC</label>
              <input
                id="search-doctor-name"
                name="name"
                type="search"
                placeholder="Dr. Perera, Cardiology, SLMC..."
                maxLength={100}
                value={nameInput}
                onChange={(event) => handleNameChange(event.target.value)}
              />
            </div>

            <div className="mc-field">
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
                <option value="">All specialisations</option>
                {specialisations.map((spec) => (
                  <option key={spec.id} value={String(spec.id)}>
                    {spec.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="mc-field">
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

            <div className="mc-field">
              <label htmlFor="search-sort">Sort Roster</label>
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

            <button type="submit" className="primary-button" style={{ height: "40px" }}>
              Apply
            </button>
          </div>

          <div className="mc-filter-toolbar">
            <div className="mc-toolbar-group" role="group" aria-label="Consultation mode">
              <span className="mc-toolbar-label">Mode</span>
              <div className="mc-segment">
                {[
                  { value: "" as const, label: "All" },
                  { value: "PHYSICAL" as const, label: "In-Clinic" },
                  { value: "ONLINE" as const, label: "Online" },
                ].map((option) => (
                  <button
                    key={option.label}
                    type="button"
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

            <div className="mc-toolbar-group" role="group" aria-label="Quick date filter">
              <span className="mc-toolbar-label">Date</span>
              <div className="mc-segment">
                <button
                  type="button"
                  aria-pressed={filters.date === ""}
                  onClick={() => applyFilters({ ...filters, name: nameInput, date: "", page: 0 })}
                >
                  Any
                </button>
                <button
                  type="button"
                  aria-pressed={todayColombo !== "" && filters.date === todayColombo}
                  onClick={() => {
                    const targetDate = todayColombo || getColomboIsoDate(0);
                    applyFilters({ ...filters, name: nameInput, date: targetDate, page: 0 });
                  }}
                >
                  Today
                </button>
                <button
                  type="button"
                  aria-pressed={tomorrowColombo !== "" && filters.date === tomorrowColombo}
                  onClick={() => {
                    const targetDate = tomorrowColombo || getColomboIsoDate(1);
                    applyFilters({ ...filters, name: nameInput, date: targetDate, page: 0 });
                  }}
                >
                  Tomorrow
                </button>
              </div>
            </div>

            <label className="mc-checkbox-toggle">
              <input
                type="checkbox"
                checked={onlyOpenSlots}
                onChange={(event) => setOnlyOpenSlots(event.target.checked)}
              />
              <span>Open slots only</span>
            </label>
          </div>

          {hasActiveFilters && (
            <div className="mc-active-filters" aria-label="Active search filters">
              <span>Filtered by:</span>
              {filters.name.trim() && (
                <button
                  type="button"
                  className="mc-filter-tag"
                  onClick={() => {
                    setNameInput("");
                    applyFilters({ ...filters, name: "", page: 0 });
                  }}
                >
                  <span>&ldquo;{filters.name.trim()}&rdquo;</span>
                  <AppIcon name="close" size={13} />
                </button>
              )}
              {filters.specialisation && (
                <button
                  type="button"
                  className="mc-filter-tag"
                  onClick={() => applyFilters({ ...filters, specialisation: "", page: 0 })}
                >
                  <span>{activeSpecialisationName}</span>
                  <AppIcon name="close" size={13} />
                </button>
              )}
              {filters.date && (
                <button
                  type="button"
                  className="mc-filter-tag"
                  onClick={() => applyFilters({ ...filters, date: "", page: 0 })}
                >
                  <span>{formatFriendlySessionDate(filters.date, todayColombo).label}</span>
                  <AppIcon name="close" size={13} />
                </button>
              )}
              {filters.sessionType && (
                <button
                  type="button"
                  className="mc-filter-tag"
                  onClick={() => applyFilters({ ...filters, sessionType: "", page: 0 })}
                >
                  <span>{filters.sessionType === "ONLINE" ? "Online" : "In-Clinic"}</span>
                  <AppIcon name="close" size={13} />
                </button>
              )}
              {onlyOpenSlots && (
                <button
                  type="button"
                  className="mc-filter-tag"
                  onClick={() => setOnlyOpenSlots(false)}
                >
                  <span>Open slots only</span>
                  <AppIcon name="close" size={13} />
                </button>
              )}
              <button type="button" className="mc-text-link" onClick={handleResetFilters}>
                Reset all
              </button>
            </div>
          )}
        </form>

        {loading ? (
          <div className="mc-state-panel" role="status" aria-label="Searching available doctors">
            <h3>Loading consultant roster...</h3>
            <p>Fetching live session schedules and remaining appointment numbers.</p>
          </div>
        ) : error ? (
          <div className="mc-state-panel" role="alert">
            <h3>Unable to load specialists right now</h3>
            <p className="auth-error">{error}</p>
            <button type="button" className="primary-button" onClick={handleRetry}>
              Try Again
            </button>
          </div>
        ) : results && displayedDoctors.length > 0 ? (
          <>
            <div className="mc-results-meta">
              <span role="status">
                Showing <strong>{displayedDoctors.length}</strong> of{" "}
                <strong>{onlyOpenSlots ? displayedDoctors.length : results.totalItems}</strong>{" "}
                specialist
                {(onlyOpenSlots ? displayedDoctors.length : results.totalItems) === 1 ? "" : "s"}
              </span>
              <span>All session times in Asia/Colombo · Lanka Care Hospital</span>
            </div>

            <div className="mc-doctor-roster">
              {displayedDoctors.map((doctor) => {
                const isExpanded = Boolean(expandedDoctorIds[doctor.id]);
                const visibleSessions = isExpanded
                  ? doctor.sessions
                  : doctor.sessions.slice(0, 3);
                const hiddenCount = Math.max(0, doctor.sessions.length - visibleSessions.length);

                return (
                  <article key={doctor.id} className="mc-doctor-row">
                    <div className="mc-doctor-profile-col">
                      <div className="mc-doctor-header">
                        <div className="mc-monogram" aria-hidden="true">
                          {getDoctorInitials(doctor.displayName)}
                        </div>
                        <div>
                          <h3 className="mc-doctor-name">
                            {formatDoctorDisplayName(doctor.displayName)}
                          </h3>
                          <span className="mc-doctor-specialty">{doctor.specialisationName}</span>
                        </div>
                      </div>

                      <p className="mc-doctor-creds">
                        {doctor.qualifications || "Consultant Specialist"} · SLMC {doctor.slmcNumber}
                      </p>

                      {doctor.bio && <p className="mc-doctor-bio">{doctor.bio}</p>}

                      <div className="mc-doctor-foot-meta">
                        <span>Standard consultation fee</span>
                        <strong>{formatFeeLkr(doctor.consultationFee)}</strong>
                      </div>
                    </div>

                    <div className="mc-doctor-sessions-col">
                      <div className="mc-sessions-subhead">
                        <span>Upcoming Sessions</span>
                        <span className="tabular-nums">
                          {doctor.sessions.length === 0
                            ? "None scheduled"
                            : `${doctor.sessions.length} session${doctor.sessions.length === 1 ? "" : "s"}`}
                        </span>
                      </div>

                      {doctor.sessions.length === 0 ? (
                        <div className="mc-sessions-empty">
                          No upcoming sessions match the selected date or consultation mode.
                        </div>
                      ) : (
                        <>
                          <ul className="mc-session-ledger">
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
                                        Math.round(
                                          (session.numbersRemaining / session.maxPatients) * 100,
                                        ),
                                      ),
                                    )
                                  : 0;
                              const tone =
                                session.numbersRemaining === 0
                                  ? "full"
                                  : session.numbersRemaining <= 3
                                    ? "low"
                                    : "open";
                              const availabilityLabel =
                                session.numbersRemaining === 0
                                  ? "Full"
                                  : session.numbersRemaining <= 3
                                    ? `Limited · ${session.numbersRemaining}/${session.maxPatients}`
                                    : `${session.numbersRemaining} of ${session.maxPatients} left`;

                              return (
                                <li key={session.id}>
                                  <div className="mc-session-row">
                                    <div className="mc-session-when">
                                      <strong>
                                        {dateInfo.relativeTag && (
                                          <span className="mc-relative-day">
                                            {dateInfo.relativeTag}
                                          </span>
                                        )}
                                        {dateInfo.label}
                                      </strong>
                                      <span>
                                        {formatSessionTime(session.startTime)} –{" "}
                                        {formatSessionTime(session.endTime)}
                                      </span>
                                    </div>

                                    <div className="mc-session-place">
                                      <span
                                        className={`mc-mode-tag ${
                                          session.sessionType === "ONLINE"
                                            ? "mc-mode-online"
                                            : "mc-mode-physical"
                                        }`}
                                      >
                                        {session.sessionType === "ONLINE" ? "Online" : "In-Clinic"}
                                      </span>
                                      {session.sessionType === "PHYSICAL" && session.roomNumber && (
                                        <span className="mc-session-room">
                                          {formatRoomLabel(session.roomNumber)}
                                        </span>
                                      )}
                                    </div>

                                    <div className={`mc-slot-status mc-slot-${tone}`}>
                                      <span className="mc-slot-label">
                                        <span>{availabilityLabel}</span>
                                      </span>
                                      <div className="mc-slot-meter" aria-hidden="true">
                                        <div
                                          className="mc-slot-meter-fill"
                                          style={{ width: `${remainingPct}%` }}
                                        />
                                      </div>
                                    </div>

                                    <div className="mc-session-fee">
                                      {formatFeeLkr(session.fee)}
                                    </div>

                                    <div>
                                      <button
                                        type="button"
                                        className={
                                          session.bookingOpen
                                            ? "mc-session-cta"
                                            : "mc-session-cta mc-session-cta-muted"
                                        }
                                        onClick={() => setSelectedSessionId(session.id)}
                                      >
                                        {session.bookingOpen ? (
                                          <>
                                            <span>Book / Details</span>
                                            <AppIcon name="arrow-right" size={14} />
                                          </>
                                        ) : (
                                          "View Details"
                                        )}
                                      </button>
                                    </div>
                                  </div>
                                </li>
                              );
                            })}
                          </ul>

                          {doctor.sessions.length > 3 && (
                            <button
                              type="button"
                              className="mc-sessions-more"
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
              <nav className="mc-pagination" aria-label="Doctor search pages">
                <button
                  type="button"
                  className="secondary-button mc-inline-btn"
                  disabled={!results.hasPrevious}
                  onClick={() => handlePageChange(results.page - 1)}
                >
                  <AppIcon name="arrow-left" size={14} />
                  <span>Previous</span>
                </button>
                <span className="tabular-nums">
                  Page <strong>{results.page + 1}</strong> of {results.totalPages}
                </span>
                <button
                  type="button"
                  className="secondary-button mc-inline-btn"
                  disabled={!results.hasNext}
                  onClick={() => handlePageChange(results.page + 1)}
                >
                  <span>Next</span>
                  <AppIcon name="arrow-right" size={14} />
                </button>
              </nav>
            )}
          </>
        ) : (
          <div className="mc-state-panel" role="status">
            <h3>No matching doctors or sessions found</h3>
            <p>
              {filters.name.trim()
                ? `No active specialist matched "${filters.name.trim()}" under the current filters.`
                : "No scheduled sessions match your selected date, department, or consultation mode."}
            </p>
            <div style={{ display: "flex", gap: "10px", flexWrap: "wrap" }}>
              <button type="button" className="primary-button" onClick={handleResetFilters}>
                Show All Specialists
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
