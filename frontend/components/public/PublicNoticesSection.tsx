"use client";

import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import type { PublicNotice } from "@/lib/public-discovery";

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
    <section id="clinic-notices" className="discovery-section" aria-labelledby="notices-heading">
      <div className="discovery-header">
        <div>
          <h2 id="notices-heading">Hospital &amp; Clinic Notices</h2>
          <p>Latest public announcements from Lanka Care Hospital.</p>
        </div>
      </div>

      {loading ? (
        <div className="discovery-state-card" role="status">
          <p className="discovery-status">Loading notices...</p>
        </div>
      ) : error ? (
        <div className="discovery-state-card" role="alert">
          <p className="auth-error">{error}</p>
        </div>
      ) : notices.length === 0 ? (
        <div className="discovery-state-card" role="status">
          <p className="discovery-status">No public clinic notices are published right now.</p>
        </div>
      ) : (
        <div className="notice-grid">
          {notices.map((notice) => (
            <article key={notice.id} className="notice-card">
              <div className="notice-card-header">
                <h3>{notice.title}</h3>
                {notice.publishedAt && (
                  <time dateTime={notice.publishedAt} className="notice-date">
                    {notice.publishedAt.slice(0, 10)}
                  </time>
                )}
              </div>
              <p className="notice-content">{notice.content}</p>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}
