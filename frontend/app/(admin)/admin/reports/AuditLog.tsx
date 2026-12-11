"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import {
  AUDIT_ACTIONS,
  AUDIT_TARGET_TYPES,
  auditActionLabel,
  type AdminAuditEventPage,
} from "@/lib/admin-audit";

/*
 * AD-04 (proposed — pending TL-01/TL-02 approval): read-only ADMIN audit log.
 * Shows operational metadata only: when, who (account id), what, and which account.
 * No names, emails, credentials or clinical content are requested or shown.
 */

const PAGE_SIZE = 20;
const ID = /^[1-9]\d{0,18}$/;

type Filters = {
  action: string;
  actorId: string;
  targetType?: string;
  targetId: string;
  fromDate: string;
  toDate: string;
};

const EMPTY_FILTERS: Filters = {
  action: "",
  actorId: "",
  targetType: "",
  targetId: "",
  fromDate: "",
  toDate: "",
};

/** Builds the BFF query. Dates are local calendar days; "to" includes the whole day. */
export function auditEventsEndpoint(filters: Filters, page: number): string | null {
  const query = new URLSearchParams({ page: String(page), size: String(PAGE_SIZE) });
  if (filters.action) query.set("action", filters.action);
  for (const key of ["actorId", "targetId"] as const) {
    const value = filters[key].trim();
    if (value) {
      if (!ID.test(value)) return null;
      query.set(key, value);
    }
  }
  const resolvedTargetType = filters.targetType?.trim() ?? "";
  if (resolvedTargetType) {
    query.set("targetType", resolvedTargetType);
  } else if (filters.targetType === undefined && filters.targetId.trim()) {
    query.set("targetType", "USER");
  }

  const from = filters.fromDate ? startOfLocalDay(filters.fromDate, 0) : null;
  const to = filters.toDate ? startOfLocalDay(filters.toDate, 1) : null;
  if ((filters.fromDate && !from) || (filters.toDate && !to)) return null;
  if (from && to && from > to) return null;
  if (from) query.set("from", from.toISOString());
  if (to) query.set("to", to.toISOString());
  return `/admin/audit-events?${query.toString()}`;
}

function startOfLocalDay(value: string, addDays: number): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return null;
  const date = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + addDays);
  return Number.isNaN(date.getTime()) ? null : date;
}

function formatTime(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? "—"
    : date.toLocaleString("en-GB", {
        timeZone: "Asia/Colombo",
        year: "numeric",
        month: "short",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
        hour12: false,
      });
}

export default function AuditLog() {
  const [draft, setDraft] = useState<Filters>(EMPTY_FILTERS);
  const [filters, setFilters] = useState<Filters>(EMPTY_FILTERS);
  const [page, setPage] = useState(0);
  const [events, setEvents] = useState<AdminAuditEventPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [filterError, setFilterError] = useState("");

  const loadEvents = useCallback(async () => {
    const endpoint = auditEventsEndpoint(filters, page);
    if (!endpoint) return;
    setLoading(true);
    setError("");
    try {
      setEvents(await apiGet<AdminAuditEventPage>(endpoint));
    } catch {
      setEvents(null);
      setError("Audit events could not be loaded. Please try again.");
    } finally {
      setLoading(false);
    }
  }, [filters, page]);

  useEffect(() => {
    const endpoint = auditEventsEndpoint(filters, page);
    if (!endpoint) return;
    let active = true;
    async function fetchEvents() {
      try {
        const response = await apiGet<AdminAuditEventPage>(endpoint!);
        if (!active) return;
        setEvents(response);
        setError("");
      } catch {
        if (!active) return;
        setEvents(null);
        setError("Audit events could not be loaded. Please try again.");
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void fetchEvents();
    return () => {
      active = false;
    };
  }, [filters, page]);

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auditEventsEndpoint(draft, 0)) {
      setFilterError("Account ids must be positive numbers, and the start date must not be after the end date.");
      return;
    }
    setFilterError("");
    setError("");
    setLoading(true);
    setPage(0);
    setFilters({ ...draft });
  }

  function clearFilters() {
    setFilterError("");
    setError("");
    setLoading(true);
    setDraft(EMPTY_FILTERS);
    setPage(0);
    setFilters(EMPTY_FILTERS);
  }

  const totalPages = events?.totalPages ?? 0;

  return (
    <section className="content-panel" aria-labelledby="audit-heading" aria-busy={loading}>
      <div className="staff-list-header">
        <h3 id="audit-heading">
          Audit events{events ? ` (${events.totalElements})` : ""}
        </h3>
        <button
          type="button"
          className="secondary-button"
          onClick={() => void loadEvents()}
          disabled={loading}
        >
          Refresh
        </button>
      </div>

      <form className="account-filters" onSubmit={applyFilters} aria-label="Audit filters" noValidate>
        <label className="staff-create-field">
          <span>Action</span>
          <select
            value={draft.action}
            onChange={(event) => setDraft({ ...draft, action: event.target.value })}
          >
            <option value="">All actions</option>
            {AUDIT_ACTIONS.map((action) => (
              <option key={action} value={action}>{auditActionLabel(action)}</option>
            ))}
          </select>
        </label>
        <label className="staff-create-field">
          <span>By account #</span>
          <input
            inputMode="numeric"
            value={draft.actorId}
            onChange={(event) => setDraft({ ...draft, actorId: event.target.value })}
            aria-invalid={filterError ? true : undefined}
            aria-describedby={filterError ? "audit-filter-error" : undefined}
          />
        </label>
        <label className="staff-create-field">
          <span>Target type</span>
          <select
            value={draft.targetType ?? ""}
            onChange={(event) => setDraft({ ...draft, targetType: event.target.value })}
          >
            <option value="">Any target</option>
            {AUDIT_TARGET_TYPES.map((type) => (
              <option key={type} value={type}>{type}</option>
            ))}
          </select>
        </label>
        <label className="staff-create-field">
          <span>Target #</span>
          <input
            inputMode="numeric"
            value={draft.targetId}
            onChange={(event) => setDraft({ ...draft, targetId: event.target.value })}
            aria-invalid={filterError ? true : undefined}
            aria-describedby={filterError ? "audit-filter-error" : undefined}
          />
        </label>
        <label className="staff-create-field">
          <span>From</span>
          <input
            type="date"
            value={draft.fromDate}
            onChange={(event) => setDraft({ ...draft, fromDate: event.target.value })}
          />
        </label>
        <label className="staff-create-field">
          <span>To</span>
          <input
            type="date"
            value={draft.toDate}
            onChange={(event) => setDraft({ ...draft, toDate: event.target.value })}
          />
        </label>
        <button type="submit" className="primary-button" disabled={loading}>Apply</button>
        <button type="button" className="secondary-button" onClick={clearFilters} disabled={loading}>
          Clear
        </button>
      </form>

      {filterError && (
        <p id="audit-filter-error" className="staff-create-alert staff-create-alert-error" role="alert">{filterError}</p>
      )}
      {error && <p className="staff-create-alert staff-create-alert-error" role="alert">{error}</p>}

      {loading ? (
        <p className="staff-list-state" role="status">Loading audit events...</p>
      ) : !events || events.items.length === 0 ? (
        <p className="staff-list-state">{error ? "" : "No audit events match these filters."}</p>
      ) : (
        <div className="staff-table-scroll">
          <table className="staff-table">
            <caption className="staff-table-caption">
              Audit events, newest first, page {page + 1}{totalPages > 1 ? ` of ${totalPages}` : ""}
            </caption>
            <thead>
              <tr>
                <th scope="col">When</th>
                <th scope="col">Action</th>
                <th scope="col">By account</th>
                <th scope="col">Target</th>
                <th scope="col">IP Address</th>
              </tr>
            </thead>
            <tbody>
              {events.items.map((item) => (
                <tr key={item.id}>
                  <td><time dateTime={item.occurredAt}>{formatTime(item.occurredAt)}</time></td>
                  <td>{auditActionLabel(item.action)}</td>
                  <td>{item.actorId ? `#${item.actorId}` : "—"}</td>
                  <td>
                    {item.targetId
                      ? `${item.targetType ? `${item.targetType} ` : ""}#${item.targetId}`
                      : "—"}
                  </td>
                  <td>{item.ipAddress || "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {totalPages > 1 && (
        <nav className="staff-pagination" aria-label="Audit event pages">
          <button
            type="button"
            className="secondary-button"
            onClick={() => {
              setLoading(true);
              setError("");
              setPage((current) => Math.max(0, current - 1));
            }}
            disabled={loading || page === 0}
          >
            Previous
          </button>
          <span aria-live="polite">Page {page + 1} of {totalPages}</span>
          <button
            type="button"
            className="secondary-button"
            onClick={() => {
              setLoading(true);
              setError("");
              setPage((current) => current + 1);
            }}
            disabled={loading || page + 1 >= totalPages}
          >
            Next
          </button>
        </nav>
      )}
    </section>
  );
}
