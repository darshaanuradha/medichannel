"use client";

import { useEffect, useState } from "react";
import { StarRating } from "@/components/common/AppIcon";
import { apiGet } from "@/lib/api";
import { formatDoctorDisplayName, type PublicFeedbackItem, type PublicFeedbackPage } from "@/lib/public-discovery";

const PATIENT_STEPS = [
  {
    number: "01",
    title: "Confirm live specialist availability",
    description:
      "Search by consultant name, SLMC registration, or clinical department and see exact remaining appointment numbers before signing in.",
  },
  {
    number: "02",
    title: "Compare in-clinic rooms and online sessions",
    description:
      "Review consultation fees, assigned clinic rooms, session windows, and booking cutoffs in Asia/Colombo time without hidden charges.",
  },
  {
    number: "03",
    title: "Reserve your token and follow the live queue",
    description:
      "Receive a sequential appointment number immediately, monitor which number is currently being seen, and access your consultation summary afterward.",
  },
];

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
        // Keep editorial journey calm if feedback endpoint is temporarily unavailable.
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
    <section
      id="how-it-works"
      className="mc-section mc-section-paper"
      aria-labelledby="journey-heading"
    >
      <div className="mc-container mc-editorial-spread">
        <div>
          <p className="mc-eyebrow">
            <span className="mc-eyebrow-rule" aria-hidden="true" />
            How Channelling Works
          </p>
          <h2 id="journey-heading" className="mc-section-title">
            Clear from schedule lookup to consultation room.
          </h2>
          <p className="mc-section-copy">
            Every booking connects directly to Lanka Care Hospital&apos;s live clinic queue and
            doctor schedule — no double-booked tokens and no guesswork in the waiting area.
          </p>

          <ol className="mc-journey-list">
            {PATIENT_STEPS.map((step) => (
              <li key={step.number}>
                <span className="mc-journey-num">{step.number}</span>
                <div>
                  <h3>{step.title}</h3>
                  <p>{step.description}</p>
                </div>
              </li>
            ))}
          </ol>
        </div>

        <div>
          <p className="mc-eyebrow">
            <span className="mc-eyebrow-rule" aria-hidden="true" />
            Patient Feedback
          </p>
          <h2 className="mc-section-title">Moderated Consultation Reviews</h2>
          <p className="mc-section-copy">
            Published exclusively from completed hospital appointments after clinical moderation.
          </p>

          {!loaded ? (
            <div className="mc-reviews-ledger">
              <div className="mc-review-entry">
                <p style={{ color: "var(--muted)", margin: 0 }}>Loading verified patient feedback...</p>
              </div>
            </div>
          ) : reviews.length > 0 ? (
            <div className="mc-reviews-ledger">
              {reviews.slice(0, 3).map((review) => (
                <article key={review.id} className="mc-review-entry">
                  <p className="mc-review-quote">&ldquo;{review.comment}&rdquo;</p>
                  <div className="mc-review-meta">
                    <span>
                      <strong>{formatDoctorDisplayName(review.doctorName)}</strong> ·{" "}
                      {review.specialisationName}
                    </span>
                    <span className="mc-rating-text" aria-label={`Rated ${review.rating} out of 5`}>
                      <StarRating rating={Math.max(1, Math.min(5, Math.round(review.rating)))} size={13} showLabel />
                    </span>
                  </div>
                </article>
              ))}
            </div>
          ) : (
            <div className="mc-reviews-ledger">
              <div className="mc-review-entry">
                <p style={{ color: "var(--muted)", margin: 0 }}>
                  Patient feedback appears here once completed consultations are reviewed and
                  approved by the hospital team.
                </p>
              </div>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
