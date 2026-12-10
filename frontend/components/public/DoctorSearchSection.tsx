"use client";

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import SessionDetailModal from "@/components/public/SessionDetailModal";
import { apiGet } from "@/lib/api";
import { subscribeSessionAvailability } from "@/lib/realtime-client";
import {
  formatFeeLkr,
  formatSessionTime,
} from "@/lib/public-discovery";
import type {
  DoctorSearchFilters,
  PublicDoctorSearchResponse,
  PublicSpecialisation,
} from "@/lib/public-discovery";

const DEFAULT_FILTERS: DoctorSearchFilters = {
  name: "",
  specialisation: "",
  date: "",
  sessionType: "",
  sort: "name_asc",
  page: 0,
  size: 6,
};

export default function DoctorSearchSection() {
  const [draftFilters, setDraftFilters] = useState<DoctorSearchFilters>(DEFAULT_FILTERS);
  const [appliedFilters, setAppliedFilters] = useState<DoctorSearchFilters>(DEFAULT_FILTERS);
  const [specialisations, setSpecialisations] = useState<PublicSpecialisation[]>([]);
  const [results, setResults] = useState<PublicDoctorSearchResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadNonce, setReloadNonce] = useState(0);
  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);

  useEffect(() => {
    let cancelled = false;

    async function fetchSpecialisations() {
      try {
        const data = await apiGet<PublicSpecialisation[]>("/public/specialisations");
        if (!cancelled) {
          setSpecialisations(data);
        }
      } catch {
        // Keep search functional even if specialisations dropdown fails to load.
      }
    }

    void fetchSpecialisations();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;

    async function fetchDoctors() {
      const query = new URLSearchParams();
      if (appliedFilters.name.trim()) {
        query.set("name", appliedFilters.name.trim());
      }
      if (appliedFilters.specialisation) {
        query.set("specialisation", appliedFilters.specialisation);
      }
      if (appliedFilters.date) {
        query.set("date", appliedFilters.date);
      }
      if (appliedFilters.sessionType) {
        query.set("sessionType", appliedFilters.sessionType);
      }
      query.set("sort", appliedFilters.sort);
      query.set("page", String(appliedFilters.page));
      query.set("size", String(appliedFilters.size));

      try {
        const data = await apiGet<PublicDoctorSearchResponse>(
          `/public/doctors?${query.toString()}`,
        );
        if (!cancelled) {
          setResults(data);
          setError("");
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
  }, [appliedFilters, reloadNonce]);

  useEffect(() => {
    const sessionIds = Array.from(
      new Set((results?.items ?? []).flatMap((doctor) => doctor.sessions.map((s) => s.id))),
    );
    if (sessionIds.length === 0) {
      return;
    }
    const cleanups = sessionIds.map((sessionId) =>
      subscribeSessionAvailability(sessionId, (payload) => {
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
                    numbersRemaining: payload.remainingSlots,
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
  }, [results?.items.length]);

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setLoading(true);
    setError("");
    setAppliedFilters({ ...draftFilters, page: 0 });
  }

  function handleResetFilters() {
    setDraftFilters(DEFAULT_FILTERS);
    setLoading(true);
    setError("");
    setAppliedFilters(DEFAULT_FILTERS);
  }

  function handlePageChange(nextPage: number) {
    setLoading(true);
    setError("");
    setAppliedFilters((current) => ({ ...current, page: nextPage }));
  }

  function handleRetry() {
    setLoading(true);
    setError("");
    setReloadNonce((current) => current + 1);
  }

  return (
    <section id="find-doctors" className="discovery-section" aria-labelledby="discovery-heading">
      <div className="discovery-header">
        <div>
          <h2 id="discovery-heading">Find a Doctor &amp; Available Sessions</h2>
          <p>
            Search active consultants by name, specialisation, date, and physical or online
            consultation type.
          </p>
        </div>
      </div>

      <form className="discovery-filters" onSubmit={handleSearchSubmit}>
        <div className="discovery-filter-field">
          <label htmlFor="search-doctor-name">Doctor Name</label>
          <input
            id="search-doctor-name"
            name="name"
            type="text"
            placeholder="e.g. Dr. Perera"
            maxLength={100}
            value={draftFilters.name}
            onChange={(event) =>
              setDraftFilters((current) => ({ ...current, name: event.target.value }))
            }
          />
        </div>

        <div className="discovery-filter-field">
          <label htmlFor="search-specialisation">Specialisation</label>
          <select
            id="search-specialisation"
            name="specialisation"
            value={draftFilters.specialisation}
            onChange={(event) =>
              setDraftFilters((current) => ({
                ...current,
                specialisation: event.target.value,
              }))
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
            value={draftFilters.date}
            onChange={(event) =>
              setDraftFilters((current) => ({ ...current, date: event.target.value }))
            }
          />
        </div>

        <div className="discovery-filter-field">
          <label htmlFor="search-session-type">Session Type</label>
          <select
            id="search-session-type"
            name="sessionType"
            value={draftFilters.sessionType}
            onChange={(event) =>
              setDraftFilters((current) => ({
                ...current,
                sessionType: event.target.value as "" | "PHYSICAL" | "ONLINE",
              }))
            }
          >
            <option value="">Physical &amp; Online</option>
            <option value="PHYSICAL">Physical (In-Clinic)</option>
            <option value="ONLINE">Online Consultation</option>
          </select>
        </div>

        <div className="discovery-filter-field">
          <label htmlFor="search-sort">Sort By</label>
          <select
            id="search-sort"
            name="sort"
            value={draftFilters.sort}
            onChange={(event) =>
              setDraftFilters((current) => ({
                ...current,
                sort: event.target.value as DoctorSearchFilters["sort"],
              }))
            }
          >
            <option value="name_asc">Name (A–Z)</option>
            <option value="name_desc">Name (Z–A)</option>
            <option value="fee_asc">Fee (Low to High)</option>
            <option value="fee_desc">Fee (High to Low)</option>
          </select>
        </div>

        <div className="discovery-filter-actions">
          <button type="submit" className="primary-button">
            Search
          </button>
          <button type="button" className="secondary-button" onClick={handleResetFilters}>
            Clear
          </button>
        </div>
      </form>

      {loading ? (
        <div className="discovery-state-card" role="status">
          <p className="discovery-status">Searching available doctors and sessions...</p>
        </div>
      ) : error ? (
        <div className="discovery-state-card" role="alert">
          <p className="auth-error">{error}</p>
          <button type="button" className="primary-button" onClick={handleRetry}>
            Try Again
          </button>
        </div>
      ) : results && results.items.length > 0 ? (
        <>
          <p className="discovery-count" role="status">
            Showing {results.items.length} of {results.totalItems} matching doctor
            {results.totalItems === 1 ? "" : "s"}
          </p>

          <div className="doctor-grid">
            {results.items.map((doctor) => (
              <article key={doctor.id} className="doctor-card">
                <div className="doctor-card-header">
                  <div>
                    <h3>{doctor.displayName}</h3>
                    <p className="doctor-meta">
                      {doctor.qualifications || "Consultant"} · SLMC {doctor.slmcNumber}
                    </p>
                  </div>
                  <span className="spec-badge">{doctor.specialisationName}</span>
                </div>

                {doctor.bio && <p className="doctor-bio">{doctor.bio}</p>}

                <p className="doctor-fee">
                  Standard Consultation: <strong>{formatFeeLkr(doctor.consultationFee)}</strong>
                </p>

                <div className="doctor-sessions">
                  <h4>Upcoming Sessions</h4>
                  {doctor.sessions.length === 0 ? (
                    <p className="discovery-status">No upcoming sessions scheduled yet.</p>
                  ) : (
                    <ul className="session-list">
                      {doctor.sessions.map((session) => (
                        <li key={session.id} className="session-item">
                          <div className="session-item-top">
                            <span className="session-date">
                              {session.sessionDate} · {formatSessionTime(session.startTime)} –{" "}
                              {formatSessionTime(session.endTime)}
                            </span>
                            <span
                              className={
                                session.sessionType === "ONLINE"
                                  ? "type-badge type-online"
                                  : "type-badge type-physical"
                              }
                            >
                              {session.sessionType}
                            </span>
                          </div>

                          <div className="session-item-meta">
                            <span>{formatFeeLkr(session.fee)}</span>
                            {session.sessionType === "PHYSICAL" && session.roomNumber && (
                              <span>Room {session.roomNumber}</span>
                            )}
                            <span
                              className={
                                session.numbersRemaining > 0
                                  ? "availability-badge availability-open"
                                  : "availability-badge availability-full"
                              }
                            >
                              {session.numbersRemaining} slot
                              {session.numbersRemaining === 1 ? "" : "s"} left
                            </span>
                          </div>

                          <div className="session-item-footer">
                            <span className="session-status-text">
                              {session.status}
                              {!session.bookingOpen ? " · Booking closed" : ""}
                            </span>
                            <button
                              type="button"
                              className="link-button"
                              onClick={() => setSelectedSessionId(session.id)}
                            >
                              View Details
                            </button>
                          </div>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              </article>
            ))}
          </div>

          {results.totalPages > 1 && (
            <nav className="discovery-pagination" aria-label="Doctor search pages">
              <button
                type="button"
                className="secondary-button"
                disabled={!results.hasPrevious}
                onClick={() => handlePageChange(results.page - 1)}
              >
                Previous
              </button>
              <span className="pagination-label">
                Page {results.page + 1} of {results.totalPages}
              </span>
              <button
                type="button"
                className="secondary-button"
                disabled={!results.hasNext}
                onClick={() => handlePageChange(results.page + 1)}
              >
                Next
              </button>
            </nav>
          )}
        </>
      ) : (
        <div className="discovery-state-card" role="status">
          <h3>No matching doctors or sessions found</h3>
          <p className="discovery-status">
            Try clearing one or more filters, choosing another date, or switching session type.
          </p>
          <button type="button" className="secondary-button" onClick={handleResetFilters}>
            Reset Filters
          </button>
        </div>
      )}

      {selectedSessionId !== null && (
        <SessionDetailModal
          key={selectedSessionId}
          sessionId={selectedSessionId}
          onClose={() => setSelectedSessionId(null)}
        />
      )}
    </section>
  );
}
