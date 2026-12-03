"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import StatCard from "@/components/common/StatCard";
import { apiGet } from "@/lib/api";
import type { AdminAccountPage } from "../users/AccountManager";

/*
 * AD-05 (proposed — pending TL-01 approval of the account API):
 * account counts read from the existing ADMIN account list endpoint (size=1, totalElements only).
 * No clinical, appointment or credential data is requested or shown.
 */

const COUNTS = [
  { key: "total", title: "Total Accounts", description: "All roles", icon: "♙", query: "" },
  { key: "doctors", title: "Doctors", description: "DOCTOR accounts", icon: "⚕", query: "&role=DOCTOR" },
  { key: "managers", title: "Managers", description: "MANAGER accounts", icon: "▣", query: "&role=MANAGER" },
  { key: "customers", title: "Patients", description: "CUSTOMER accounts", icon: "♧", query: "&role=CUSTOMER" },
  { key: "inactive", title: "Inactive", description: "Accounts that cannot sign in", icon: "⊘", query: "&active=false" },
] as const;

type CountKey = (typeof COUNTS)[number]["key"];

export function accountCountEndpoint(query: string): string {
  return `/admin/accounts?page=0&size=1${query}`;
}

export default function AccountOverview() {
  const [counts, setCounts] = useState<Record<CountKey, number> | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all(COUNTS.map((count) => apiGet<AdminAccountPage>(accountCountEndpoint(count.query))))
      .then((pages) => {
        if (cancelled) return;
        setCounts(Object.fromEntries(
          COUNTS.map((count, index) => [count.key, pages[index].totalElements]),
        ) as Record<CountKey, number>);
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
      {failed && <p role="alert">Account counts could not be loaded.</p>}

      <div className="stats-grid" aria-busy={!counts && !failed}>
        {COUNTS.map((count) => (
          <StatCard
            key={count.key}
            title={count.title}
            value={counts ? counts[count.key] : "—"}
            description={count.description}
            icon={count.icon}
          />
        ))}
      </div>

      <div className="content-panel">
        <h3>Account administration</h3>
        <p style={{ color: "#64748b", fontSize: "14px" }}>
          Create DOCTOR and MANAGER accounts or change account access on the{" "}
          <Link href="/admin/users">User Management</Link> page. Audit activity will appear here
          once the audit log is approved.
        </p>
      </div>
    </>
  );
}
