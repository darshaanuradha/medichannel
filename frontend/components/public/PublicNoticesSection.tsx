"use client";

import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import { formatFriendlySessionDate, type PublicNotice } from "@/lib/public-discovery";

export default function PublicNoticesSection() {
  const [notices, setNotices] = useState<PublicNotice[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;

    async function fetchNotices() {
      try {
        const data = await apiGet<PublicNotice[]>("/public/notices");
        if (!cancelled) {
          setNotices(data);
          setError("");
        }
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load hospital notices right now.",
          );
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void fetchNotices();
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <section
      id="clinic-notices"
      className="mc-section mc-section-white"
      aria-labelledby="notices-heading"
    >
      <div className="mc-container">
        <div className="mc-roster-head" style={{ marginBottom: 0 }}>
          <div>
            <p className="mc-eyebrow">
              <span className="mc-eyebrow-rule" aria-hidden="true" />
              Hospital Bulletin
            </p>
            <h2 id="notices-heading" className="mc-section-title">
              Hospital &amp; Clinic Notices
            </h2>
            <p className="mc-section-copy">
              Clinic hour updates, room advisories, and announcements published by Lanka Care Hospital.
            </p>
          </div>
          {!loading && notices.length > 0 && (
            <span className="tabular-nums" style={{ fontSize: "13px", color: "var(--muted)" }}>
              {notices.length} active {notices.length === 1 ? "notice" : "notices"}
            </span>
          )}
        </div>

        {loading ? (
          <div className="mc-bulletin-ledger" role="status" aria-label="Loading hospital notices">
            <div className="mc-bulletin-row">
              <span className="mc-bulletin-date">Loading</span>
              <div className="mc-bulletin-body">
                <p>Checking active hospital advisories...</p>
              </div>
            </div>
          </div>
        ) : error ? (
          <div className="mc-bulletin-ledger" role="alert">
            <div className="mc-bulletin-row">
              <span className="mc-bulletin-date">Unavailable</span>
              <div className="mc-bulletin-body">
                <p className="auth-error">{error}</p>
              </div>
            </div>
          </div>
        ) : notices.length === 0 ? (
          <div className="mc-bulletin-ledger" role="status">
            <div className="mc-bulletin-row">
              <span className="mc-bulletin-date">Normal Hours</span>
              <div className="mc-bulletin-body">
                <p>All clinics are operating on normal schedule. No special notices right now.</p>
              </div>
            </div>
          </div>
        ) : (
          <div className="mc-bulletin-ledger">
            {notices.map((notice) => {
              const isoDate = notice.publishedAt ? notice.publishedAt.slice(0, 10) : null;
              const formattedDate = isoDate ? formatFriendlySessionDate(isoDate).label : "Hospital Notice";
              return (
                <article key={notice.id} className="mc-bulletin-row">
                  <time
                    dateTime={notice.publishedAt ?? undefined}
                    className="mc-bulletin-date"
                  >
                    {formattedDate}
                  </time>
                  <div className="mc-bulletin-body">
                    <h3>{notice.title}</h3>
                    <p>{notice.content}</p>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
