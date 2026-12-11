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
    <section id="clinic-notices" className="landing-section notices-section" aria-labelledby="notices-heading">
      <div className="landing-container">
        <div className="section-heading-block section-heading-row">
          <div>
            <span className="section-eyebrow">HOSPITAL UPDATES</span>
            <h2 id="notices-heading">Hospital &amp; Clinic Notices</h2>
            <p>Important announcements, clinic hour updates, and patient advisories from Lanka Care Hospital.</p>
          </div>
          {!loading && notices.length > 0 && (
            <span className="notices-count-pill">
              {notices.length} active {notices.length === 1 ? "notice" : "notices"}
            </span>
          )}
        </div>

        {loading ? (
          <div className="notice-grid" role="status" aria-label="Loading hospital notices">
            {[1, 2].map((item) => (
              <div key={item} className="notice-card skeleton-card">
                <div className="skeleton-line skeleton-w-60" />
                <div className="skeleton-line skeleton-w-100" />
                <div className="skeleton-line skeleton-w-80" />
              </div>
            ))}
          </div>
        ) : error ? (
          <div className="discovery-state-card" role="alert">
            <p className="auth-error">{error}</p>
          </div>
        ) : notices.length === 0 ? (
          <div className="discovery-state-card notice-empty-card" role="status">
            <div className="empty-state-icon" aria-hidden="true">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
                <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
                <path d="M13.73 21a2 2 0 0 1-3.46 0" />
              </svg>
            </div>
            <p className="discovery-status">All clinics are operating on normal schedule. No special notices right now.</p>
          </div>
        ) : (
          <div className="notice-grid">
            {notices.map((notice) => {
              const isoDate = notice.publishedAt ? notice.publishedAt.slice(0, 10) : null;
              const formattedDate = isoDate ? formatFriendlySessionDate(isoDate).label : null;
              return (
                <article key={notice.id} className="notice-card notice-card-enhanced">
                  <div className="notice-card-accent" aria-hidden="true" />
                  <div className="notice-card-body">
                    <div className="notice-card-header">
                      <div className="notice-title-wrap">
                        <span className="notice-badge-icon" aria-hidden="true">
                          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                            <circle cx="12" cy="12" r="10" />
                            <line x1="12" y1="8" x2="12" y2="12" />
                            <line x1="12" y1="16" x2="12.01" y2="16" />
                          </svg>
                        </span>
                        <h3>{notice.title}</h3>
                      </div>
                      {notice.publishedAt && (
                        <time dateTime={notice.publishedAt} className="notice-date">
                          {formattedDate ?? notice.publishedAt.slice(0, 10)}
                        </time>
                      )}
                    </div>
                    <p className="notice-content">{notice.content}</p>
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
