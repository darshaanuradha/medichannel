"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import {
  auditActionLabel,
  type AdminAuditEventPage,
  type AdminSystemOverview,
} from "@/lib/admin-audit";

/*
 * AD-04 (proposed — pending TL-01/TL-02 approval): last-24-hour event counts and the five most
 * recent audit events. Counts and account ids only.
 */

const CARDS = [
  { key: "auditEvents", title: "Audit Events", description: "Last 24 hours", icon: "shield-check" },
  { key: "accountsCreated", title: "Accounts Created", description: "Last 24 hours", icon: "user-plus" },
  { key: "accountsDeactivated", title: "Deactivations", description: "Last 24 hours", icon: "user-x" },
  { key: "passwordResets", title: "Password Resets", description: "Last 24 hours", icon: "key-round" },
] as const;

export const RECENT_EVENTS_ENDPOINT = "/admin/audit-events?page=0&size=5";

export default function SystemOverview() {
  const [overview, setOverview] = useState<AdminSystemOverview | null>(null);
  const [recent, setRecent] = useState<AdminAuditEventPage | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      apiGet<AdminSystemOverview>("/admin/system-overview"),
      apiGet<AdminAuditEventPage>(RECENT_EVENTS_ENDPOINT),
    ])
      .then(([counts, events]) => {
        if (cancelled) return;
        setOverview(counts);
        setRecent(events);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <>
      <h3 style={{ margin: "24px 0 12px" }}>System activity</h3>
      {failed && <p role="alert">System activity could not be loaded.</p>}

      <div className="stats-grid" aria-busy={!overview && !failed}>
        {CARDS.map((card) => (
          <StatCard
            key={card.key}
            title={card.title}
            value={overview ? overview[card.key] : "—"}
            description={card.description}
            icon={card.icon}
          />
        ))}
      </div>

      <section className="content-panel" aria-labelledby="recent-activity-heading">
        <h3 id="recent-activity-heading">Recent activity</h3>
        {recent && recent.items.length === 0 && (
          <p style={{ color: "#64748b", fontSize: "14px" }}>No audit events yet.</p>
        )}
        {recent && recent.items.length > 0 && (
          <ul style={{ margin: 0, paddingLeft: "18px", fontSize: "14px" }}>
            {recent.items.map((item) => (
              <li key={item.id}>
                <time dateTime={item.occurredAt}>
                  {new Date(item.occurredAt).toLocaleString("en-GB", {
                    timeZone: "Asia/Colombo",
                    year: "numeric",
                    month: "short",
                    day: "2-digit",
                    hour: "2-digit",
                    minute: "2-digit",
                    second: "2-digit",
                    hour12: false,
                  })}
                </time>
                {" — "}
                {auditActionLabel(item.action)}
                {item.targetId
                  ? ` on ${item.targetType ? item.targetType.toLowerCase() : "account"} #${item.targetId}`
                  : ""}
                {item.actorId ? ` by #${item.actorId}` : ""}
                {item.ipAddress ? ` (${item.ipAddress})` : ""}
              </li>
            ))}
          </ul>
        )}
        <p style={{ color: "#64748b", fontSize: "14px" }}>
          See the full <Link href="/admin/reports">Audit Log</Link>.
        </p>
      </section>
    </>
  );
}
