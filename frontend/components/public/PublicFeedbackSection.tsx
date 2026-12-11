"use client";

import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import type { PublicFeedbackItem, PublicFeedbackPage } from "@/lib/public-discovery";

const TRUST_PILLARS = [
  {
    title: "SLMC-Verified Specialists",
    description: "Every consultant profile lists verified Sri Lanka Medical Council registration and clinical qualifications.",
    icon: (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" />
        <path d="m9 12 2 2 4-4" />
      </svg>
    ),
  },
  {
    title: "Real-Time Slot Availability",
    description: "See exact remaining appointment numbers update live so you never waste time chasing full sessions.",
    icon: (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <circle cx="12" cy="12" r="10" />
        <polyline points="12 6 12 12 16 14" />
      </svg>
    ),
  },
  {
    title: "In-Clinic & Online Care",
    description: "Book physical hospital room sessions or join private encrypted online consultations from home.",
    icon: (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <rect x="2" y="4" width="20" height="14" rx="2" />
        <path d="M8 20h8" />
        <path d="M12 18v2" />
      </svg>
    ),
  },
  {
    title: "Live Queue & Digital Summary",
    description: "Track your token progress in real time and access your consultation notes & prescription anytime.",
    icon: (
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
        <polyline points="14 2 14 8 20 8" />
        <line x1="8" y1="13" x2="16" y2="13" />
        <line x1="8" y1="17" x2="13" y2="17" />
      </svg>
    ),
  },
];

function renderStars(rating: number) {
  const clamped = Math.max(1, Math.min(5, Math.round(rating)));
  return (
    <div className="feedback-stars" aria-label={`${clamped} out of 5 stars`}>
      {[1, 2, 3, 4, 5].map((star) => (
        <svg
          key={star}
          width="15"
          height="15"
          viewBox="0 0 24 24"
          fill={star <= clamped ? "currentColor" : "none"}
          stroke="currentColor"
          strokeWidth="2"
          className={star <= clamped ? "star-filled" : "star-empty"}
          aria-hidden="true"
        >
          <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" />
        </svg>
      ))}
    </div>
  );
}

export default function PublicFeedbackSection() {
  const [reviews, setReviews] = useState<PublicFeedbackItem[]>([]);
  const [loaded, setLoaded] = useState(false);

  useEffect(() => {
    let cancelled = false;
    async function loadApprovedReviews() {
      try {
        const data = await apiGet<PublicFeedbackPage>("/public/feedback?page=0&size=6");
        if (!cancelled && Array.isArray(data.content)) {
          setReviews(data.content.filter((item) => item.comment && item.comment.trim().length > 0));
        }
      } catch {
        // Keep section calm with trust pillars if feedback endpoint is temporarily unavailable.
      } finally {
        if (!cancelled) {
          setLoaded(true);
        }
      }
    }
    void loadApprovedReviews();
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <section className="landing-section trust-section" aria-labelledby="trust-heading">
      <div className="landing-container">
        <div className="section-heading-block">
          <span className="section-eyebrow">BUILT FOR CALM, RELIABLE CARE</span>
          <h2 id="trust-heading">Why Patients Choose MediChannel</h2>
          <p>
            Designed around patient clarity, accurate hospital schedules, and seamless clinic coordination.
          </p>
        </div>

        <div className="trust-pillars-grid">
          {TRUST_PILLARS.map((pillar) => (
            <article key={pillar.title} className="trust-pillar-card">
              <div className="trust-pillar-icon" aria-hidden="true">
                {pillar.icon}
              </div>
              <h3>{pillar.title}</h3>
              <p>{pillar.description}</p>
            </article>
          ))}
        </div>

        {loaded && reviews.length > 0 && (
          <div className="verified-reviews-block">
            <div className="reviews-subhead">
              <h3>Verified Patient Experiences</h3>
              <span>Moderated reviews from completed consultations</span>
            </div>
            <div className="reviews-grid">
              {reviews.slice(0, 3).map((review) => (
                <article key={review.id} className="review-card">
                  <div className="review-card-top">
                    {renderStars(review.rating)}
                    <span className="review-verified-pill">Verified Visit</span>
                  </div>
                  <p className="review-quote">&ldquo;{review.comment}&rdquo;</p>
                  <div className="review-footer">
                    <strong>{review.doctorName}</strong>
                    <span>{review.specialisationName}</span>
                  </div>
                </article>
              ))}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
