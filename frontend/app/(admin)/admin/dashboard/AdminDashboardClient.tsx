"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import AppIcon, { type IconName } from "@/components/common/AppIcon";
import { apiGet } from "@/lib/api";
import {
    auditActionLabel,
    type AdminAuditEvent,
    type AdminAuditEventPage,
    type AdminSystemOverview,
} from "@/lib/admin-audit";
import type { AdminAccountPage } from "../users/AccountManager";
import { accountCountEndpoint } from "./AccountOverview";
import { RECENT_EVENTS_ENDPOINT } from "./SystemOverview";

type CountKey = "total" | "doctors" | "managers" | "customers" | "inactive";

const COUNT_QUERIES: ReadonlyArray<{ key: CountKey; query: string }> = [
    { key: "total", query: "" },
    { key: "doctors", query: "&role=DOCTOR" },
    { key: "managers", query: "&role=MANAGER" },
    { key: "customers", query: "&role=CUSTOMER" },
    { key: "inactive", query: "&active=false" },
];

type EventTone = "positive" | "warning" | "danger" | "neutral";

function getAuditEventMeta(action: string): { tone: EventTone; icon: IconName } {
    if (
        action.includes("DEACTIVATED")
        || action.includes("FAILED")
        || action.includes("CANCELLED")
        || action.includes("DELETED")
        || action.includes("HIDDEN")
    ) {
        return { tone: "danger", icon: "alert-triangle" };
    }
    if (
        action.includes("PASSWORD")
        || action.includes("REISSUED")
        || action.includes("DELAYED")
    ) {
        return { tone: "warning", icon: "key-round" };
    }
    if (
        action.includes("CREATED")
        || action.includes("ACTIVATED")
        || action.includes("UNLOCKED")
        || action.includes("SUCCEEDED")
        || action.includes("APPROVED")
        || action.includes("PUBLISHED")
    ) {
        return { tone: "positive", icon: "check-circle" };
    }
    return { tone: "neutral", icon: "activity" };
}

function formatColomboTimestamp(iso: string): string {
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) {
        return iso;
    }
    return date.toLocaleString("en-GB", {
        timeZone: "Asia/Colombo",
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
        hour12: false,
    });
}

function formatColomboTimeOnly(date: Date): string {
    return date.toLocaleTimeString("en-GB", {
        timeZone: "Asia/Colombo",
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
        hour12: false,
    });
}

function formatPercent(part: number, total: number): number {
    if (total <= 0) return 0;
    return Math.round((part / total) * 100);
}

function formatTargetBadge(item: AdminAuditEvent): string | null {
    if (!item.targetId) return null;
    const label = item.targetType
        ? item.targetType.charAt(0) + item.targetType.slice(1).toLowerCase()
        : "Account";
    return `${label} #${item.targetId}`;
}

function formatIpDisplay(ip: string): string {
    if (ip === "0:0:0:0:0:0:0:1" || ip === "::1" || ip === "127.0.0.1") {
        return "localhost";
    }
    return ip;
}

export default function AdminDashboardClient() {
    const [counts, setCounts] = useState<Record<CountKey, number> | null>(null);
    const [overview, setOverview] = useState<AdminSystemOverview | null>(null);
    const [recent, setRecent] = useState<AdminAuditEventPage | null>(null);
    const [accountsFailed, setAccountsFailed] = useState(false);
    const [activityFailed, setActivityFailed] = useState(false);
    const [refreshing, setRefreshing] = useState(false);
    const [lastUpdated, setLastUpdated] = useState<string>("");

    const loadDashboard = useCallback(async (isRefresh = false) => {
        if (isRefresh) {
            setRefreshing(true);
        }

        const [accountResult, activityResult] = await Promise.allSettled([
            Promise.all(
                COUNT_QUERIES.map((item) =>
                    apiGet<AdminAccountPage>(accountCountEndpoint(item.query)),
                ),
            ),
            Promise.all([
                apiGet<AdminSystemOverview>("/admin/system-overview"),
                apiGet<AdminAuditEventPage>(RECENT_EVENTS_ENDPOINT),
            ]),
        ]);

        if (accountResult.status === "fulfilled") {
            const pages = accountResult.value;
            setCounts(
                Object.fromEntries(
                    COUNT_QUERIES.map((item, idx) => [item.key, pages[idx].totalElements]),
                ) as Record<CountKey, number>,
            );
            setAccountsFailed(false);
        } else {
            setAccountsFailed(true);
        }

        if (activityResult.status === "fulfilled") {
            const [sysOverview, auditPage] = activityResult.value;
            setOverview(sysOverview);
            setRecent(auditPage);
            setActivityFailed(false);
        } else {
            setActivityFailed(true);
        }

        setLastUpdated(formatColomboTimeOnly(new Date()));
        setRefreshing(false);
    }, []);

    useEffect(() => {
        let active = true;
        void (async () => {
            if (active) {
                await loadDashboard(false);
            }
        })();
        return () => {
            active = false;
        };
    }, [loadDashboard]);

    const totalAccounts = counts?.total ?? 0;
    const doctorCount = counts?.doctors ?? 0;
    const managerCount = counts?.managers ?? 0;
    const customerCount = counts?.customers ?? 0;
    const inactiveCount = counts?.inactive ?? 0;
    const activeCount = Math.max(totalAccounts - inactiveCount, 0);
    const adminOtherCount = Math.max(
        totalAccounts - doctorCount - managerCount - customerCount,
        0,
    );
    const activeRate = counts ? formatPercent(activeCount, totalAccounts) : null;

    const accountCards = [
        {
            key: "total",
            title: "Total Accounts",
            value: counts ? totalAccounts : "—",
            subtitle: counts ? `${activeCount} active across all roles` : "All roles",
            chip: activeRate !== null ? `${activeRate}% active` : "All roles",
            pct: activeRate ?? 0,
            icon: "users" as IconName,
            tone: "navy",
        },
        {
            key: "doctors",
            title: "Doctors",
            value: counts ? doctorCount : "—",
            subtitle: "DOCTOR accounts",
            chip: counts ? `${formatPercent(doctorCount, totalAccounts)}% share` : "DOCTOR",
            pct: formatPercent(doctorCount, totalAccounts),
            icon: "stethoscope" as IconName,
            tone: "teal",
        },
        {
            key: "managers",
            title: "Managers",
            value: counts ? managerCount : "—",
            subtitle: "MANAGER accounts",
            chip: counts ? `${formatPercent(managerCount, totalAccounts)}% share` : "MANAGER",
            pct: formatPercent(managerCount, totalAccounts),
            icon: "user-cog" as IconName,
            tone: "sky",
        },
        {
            key: "customers",
            title: "Patients",
            value: counts ? customerCount : "—",
            subtitle: "CUSTOMER accounts",
            chip: counts ? `${formatPercent(customerCount, totalAccounts)}% share` : "CUSTOMER",
            pct: formatPercent(customerCount, totalAccounts),
            icon: "heart-pulse" as IconName,
            tone: "indigo",
        },
        {
            key: "inactive",
            title: "Inactive",
            value: counts ? inactiveCount : "—",
            subtitle: "Cannot sign in",
            chip: counts && inactiveCount === 0 ? "All clear" : "Blocked",
            pct: formatPercent(inactiveCount, totalAccounts),
            icon: "user-x" as IconName,
            tone: inactiveCount > 0 ? "danger" : "copper",
        },
    ];

    const distribution = [
        {
            key: "doctors",
            label: "Doctors",
            count: doctorCount,
            pct: formatPercent(doctorCount, totalAccounts),
            tone: "teal",
            icon: "stethoscope" as IconName,
        },
        {
            key: "managers",
            label: "Managers",
            count: managerCount,
            pct: formatPercent(managerCount, totalAccounts),
            tone: "sky",
            icon: "user-cog" as IconName,
        },
        {
            key: "patients",
            label: "Patients",
            count: customerCount,
            pct: formatPercent(customerCount, totalAccounts),
            tone: "indigo",
            icon: "heart-pulse" as IconName,
        },
        {
            key: "admins",
            label: "Administrators",
            count: adminOtherCount,
            pct: formatPercent(adminOtherCount, totalAccounts),
            tone: "navy",
            icon: "shield-check" as IconName,
        },
    ];

    const securityMetrics = [
        {
            key: "auditEvents",
            label: "Audit Events",
            value: overview ? overview.auditEvents : "—",
            note: "Last 24 hours",
            icon: "shield-check" as IconName,
            tone: "navy",
        },
        {
            key: "accountsCreated",
            label: "Accounts Created",
            value: overview ? overview.accountsCreated : "—",
            note: "Last 24 hours",
            icon: "user-plus" as IconName,
            tone: "teal",
        },
        {
            key: "accountsDeactivated",
            label: "Deactivations",
            value: overview ? overview.accountsDeactivated : "—",
            note: "Last 24 hours",
            icon: "user-x" as IconName,
            tone: "danger",
        },
        {
            key: "passwordResets",
            label: "Password Resets",
            value: overview ? overview.passwordResets : "—",
            note: "Last 24 hours",
            icon: "key-round" as IconName,
            tone: "copper",
        },
    ];

    const loadingCounts = !counts && !accountsFailed;
    const loadingActivity = !overview && !activityFailed;

    return (
        <div className="adm-dashboard">
            {/* Executive Command Hero */}
            <section className="adm-hero" aria-label="Administration command header">
                <div className="adm-hero-copy">
                    <div className="adm-hero-kicker-row">
                        <span className="adm-hero-kicker">
                            MediChannel Workspace · System Administration
                        </span>
                        <span className="adm-status-pill">
                            <span className="adm-status-dot" aria-hidden="true" />
                            Operational
                        </span>
                    </div>
                    <h2>Administration Dashboard</h2>
                    <p>
                        Monitor account directory health, provision clinical staff logins, and review
                        24-hour security audit telemetry across MediChannel.
                    </p>
                    <div className="adm-hero-meta">
                        <span className="adm-meta-chip">
                            <AppIcon name="clock" size={13} />
                            <span>
                                {lastUpdated
                                    ? `Synced ${lastUpdated} (Asia/Colombo)`
                                    : "Asia/Colombo live telemetry"}
                            </span>
                        </span>
                        <button
                            type="button"
                            className="adm-refresh-btn"
                            onClick={() => void loadDashboard(true)}
                            disabled={refreshing}
                        >
                            <AppIcon
                                name="refresh-cw"
                                size={13}
                                className={refreshing ? "adm-spin" : undefined}
                            />
                            <span>{refreshing ? "Refreshing..." : "Refresh"}</span>
                        </button>
                    </div>
                </div>

                <div className="adm-hero-actions">
                    <Link href="/admin/users" className="adm-btn-primary">
                        <AppIcon name="users" size={16} />
                        <span>Manage Users</span>
                    </Link>
                    <Link href="/admin/reports" className="adm-btn-ghost">
                        <AppIcon name="shield-check" size={16} />
                        <span>Audit Log</span>
                    </Link>
                </div>
            </section>

            {/* Graceful Error Banner */}
            {(accountsFailed || activityFailed) && (
                <div className="adm-alert" role="alert">
                    <div className="adm-alert-text">
                        <AppIcon name="alert-triangle" size={16} />
                        <span>
                            {accountsFailed && activityFailed
                                ? "Account counts and system activity could not be loaded."
                                : accountsFailed
                                    ? "Account counts could not be loaded."
                                    : "System activity could not be loaded."}
                        </span>
                    </div>
                    <button
                        type="button"
                        className="secondary-button"
                        onClick={() => void loadDashboard(true)}
                    >
                        Retry
                    </button>
                </div>
            )}

            {/* 5-Column Wide Executive Account Directory Cards */}
            <section
                className="adm-account-grid"
                aria-label="Account directory overview"
                aria-busy={loadingCounts}
            >
                {accountCards.map((card) => (
                    <article
                        key={card.key}
                        className={`adm-kpi-card adm-kpi-${card.tone}`}
                    >
                        <div className="adm-kpi-top">
                            <span
                                className={`adm-kpi-squircle adm-icon-${card.tone}`}
                                aria-hidden="true"
                            >
                                <AppIcon name={card.icon} size={19} />
                            </span>
                            <span className={`adm-kpi-chip adm-chip-${card.tone}`}>
                                {card.chip}
                            </span>
                        </div>

                        <div className="adm-kpi-body">
                            <span className="adm-kpi-label">{card.title}</span>
                            <div className="adm-kpi-value tabular-nums">{card.value}</div>
                        </div>

                        <div className="adm-kpi-meter" aria-hidden="true">
                            <span
                                className={`adm-kpi-meter-fill adm-fill-${card.tone}`}
                                style={{ width: `${card.pct}%` }}
                            />
                        </div>

                        <div className="adm-kpi-foot">
                            <span className="adm-foot-muted">{card.subtitle}</span>
                        </div>
                    </article>
                ))}
            </section>

            {/* Wide 2-Column Bento Workspace */}
            <div className="adm-bento-grid">
                {/* Left Primary Column */}
                <div className="adm-bento-main">
                    {/* 24-Hour System Activity Pulse */}
                    <section className="adm-card" aria-labelledby="security-pulse-heading">
                        <div className="adm-card-header">
                            <div>
                                <span className="adm-card-kicker">24-Hour Telemetry</span>
                                <h3 id="security-pulse-heading">System Activity</h3>
                            </div>
                            <Link href="/admin/reports" className="adm-card-link">
                                <span>Inspect audit log</span>
                                <AppIcon name="arrow-right" size={14} />
                            </Link>
                        </div>

                        <div className="adm-pulse-grid" aria-busy={loadingActivity}>
                            {securityMetrics.map((metric) => (
                                <div
                                    key={metric.key}
                                    className={`adm-pulse-tile adm-pulse-${metric.tone}`}
                                >
                                    <span
                                        className={`adm-pulse-icon adm-icon-${metric.tone}`}
                                        aria-hidden="true"
                                    >
                                        <AppIcon name={metric.icon} size={18} />
                                    </span>
                                    <div className="adm-pulse-content">
                                        <span className="adm-pulse-label">{metric.label}</span>
                                        <strong className="adm-pulse-val tabular-nums">
                                            {metric.value}
                                        </strong>
                                        <span className="adm-pulse-note">{metric.note}</span>
                                    </div>
                                </div>
                            ))}
                        </div>
                    </section>

                    {/* Recent Audit Events Feed */}
                    <section className="adm-card" aria-labelledby="recent-activity-heading">
                        <div className="adm-card-header">
                            <div>
                                <span className="adm-card-kicker">Live Security Feed</span>
                                <h3 id="recent-activity-heading">Recent Activity</h3>
                            </div>
                            <span className="adm-count-badge">
                                {recent ? `Latest ${recent.items.length} events` : "Latest 5 events"}
                            </span>
                        </div>

                        {loadingActivity ? (
                            <div
                                className="adm-timeline-skeleton"
                                role="status"
                                aria-label="Loading recent audit events"
                            >
                                <div className="adm-skeleton-row" />
                                <div className="adm-skeleton-row" />
                                <div className="adm-skeleton-row" />
                            </div>
                        ) : recent && recent.items.length === 0 ? (
                            <div className="adm-empty-state">
                                <span className="adm-empty-icon" aria-hidden="true">
                                    <AppIcon name="shield-check" size={20} />
                                </span>
                                <p>No audit events recorded yet.</p>
                            </div>
                        ) : recent ? (
                            <ol className="adm-timeline">
                                {recent.items.map((item) => {
                                    const meta = getAuditEventMeta(item.action);
                                    const targetBadge = formatTargetBadge(item);
                                    return (
                                        <li key={item.id} className="adm-timeline-item">
                                            <span
                                                className={`adm-event-badge adm-event-${meta.tone}`}
                                                aria-hidden="true"
                                            >
                                                <AppIcon name={meta.icon} size={15} />
                                            </span>

                                            <div className="adm-event-body">
                                                <div className="adm-event-title">
                                                    {auditActionLabel(item.action)}
                                                </div>
                                                <div className="adm-event-meta">
                                                    {targetBadge && (
                                                        <span className="adm-event-tag">
                                                            {targetBadge}
                                                        </span>
                                                    )}
                                                    {item.actorId && (
                                                        <span className="adm-event-actor">
                                                            By #{item.actorId}
                                                        </span>
                                                    )}
                                                    {item.ipAddress && (
                                                        <span
                                                            className="adm-event-ip"
                                                            title={`Client IP: ${item.ipAddress}`}
                                                        >
                                                            {formatIpDisplay(item.ipAddress)}
                                                        </span>
                                                    )}
                                                </div>
                                            </div>

                                            <time
                                                className="adm-event-time tabular-nums"
                                                dateTime={item.occurredAt}
                                            >
                                                {formatColomboTimestamp(item.occurredAt)}
                                            </time>
                                        </li>
                                    );
                                })}
                            </ol>
                        ) : null}

                        <div className="adm-card-footer">
                            <span className="adm-footer-hint">
                                Operational metadata only — patient clinical notes are never shown here.
                            </span>
                            <Link href="/admin/reports" className="adm-card-link">
                                <span>Full Audit Log</span>
                                <AppIcon name="arrow-right" size={14} />
                            </Link>
                        </div>
                    </section>
                </div>

                {/* Right Governance Column */}
                <div className="adm-bento-side">
                    {/* Account Role Distribution & Access Health */}
                    <section className="adm-card" aria-labelledby="account-distribution-heading">
                        <div className="adm-card-header">
                            <div>
                                <span className="adm-card-kicker">Directory Breakdown</span>
                                <h3 id="account-distribution-heading">Account Distribution</h3>
                            </div>
                            <Link href="/admin/users" className="adm-card-link">
                                <span>User Management</span>
                                <AppIcon name="arrow-right" size={14} />
                            </Link>
                        </div>

                        <div className="adm-bar-track" aria-hidden="true">
                            {distribution.map((seg) =>
                                seg.count > 0 ? (
                                    <span
                                        key={seg.key}
                                        className={`adm-bar-seg adm-bar-${seg.tone}`}
                                        style={{ width: `${Math.max(seg.pct, 4)}%` }}
                                    />
                                ) : null,
                            )}
                        </div>

                        <ul className="adm-dist-list">
                            {distribution.map((row) => (
                                <li key={row.key} className="adm-dist-row">
                                    <div className="adm-dist-left">
                                        <span
                                            className={`adm-dist-dot adm-bar-${row.tone}`}
                                            aria-hidden="true"
                                        />
                                        <AppIcon name={row.icon} size={15} className="adm-dist-icon" />
                                        <span className="adm-dist-name">{row.label}</span>
                                    </div>
                                    <div className="adm-dist-right tabular-nums">
                                        <strong>{counts ? row.count : "—"}</strong>
                                        <span>{counts ? `${row.pct}%` : ""}</span>
                                    </div>
                                </li>
                            ))}
                        </ul>

                        <div className="adm-health-box">
                            <div className="adm-health-top">
                                <span>Account Access Health</span>
                                <strong className="tabular-nums">
                                    {activeRate !== null ? `${activeRate}% Active` : "—"}
                                </strong>
                            </div>
                            <div className="adm-health-bar" aria-hidden="true">
                                <div
                                    className="adm-health-fill"
                                    style={{ width: `${activeRate ?? 0}%` }}
                                />
                            </div>
                            <p className="adm-health-note">
                                {counts
                                    ? inactiveCount === 0
                                        ? "All registered accounts are active and able to sign in."
                                        : `${inactiveCount} inactive account${inactiveCount === 1 ? "" : "s"} currently blocked from sign-in.`
                                    : "Checking account activation status..."}
                            </p>
                        </div>
                    </section>

                    {/* Account Administration Shortcuts */}
                    <section className="adm-card" aria-labelledby="quick-admin-heading">
                        <div className="adm-card-header">
                            <div>
                                <span className="adm-card-kicker">Governance Shortcuts</span>
                                <h3 id="quick-admin-heading">Account Administration</h3>
                            </div>
                        </div>

                        <div className="adm-action-list">
                            <Link href="/admin/users" className="adm-action-tile">
                                <span className="adm-action-icon adm-icon-navy" aria-hidden="true">
                                    <AppIcon name="user-plus" size={17} />
                                </span>
                                <span className="adm-action-text">
                                    <strong>Create Staff Account</strong>
                                    <small>Provision DOCTOR or MANAGER login</small>
                                </span>
                                <AppIcon name="chevron-right" size={16} className="adm-action-arrow" />
                            </Link>

                            <Link href="/admin/users" className="adm-action-tile">
                                <span className="adm-action-icon adm-icon-teal" aria-hidden="true">
                                    <AppIcon name="badge-check" size={17} />
                                </span>
                                <span className="adm-action-text">
                                    <strong>Activation Codes</strong>
                                    <small>Issue or reissue staff onboarding codes</small>
                                </span>
                                <AppIcon name="chevron-right" size={16} className="adm-action-arrow" />
                            </Link>

                            <Link href="/admin/users" className="adm-action-tile">
                                <span className="adm-action-icon adm-icon-copper" aria-hidden="true">
                                    <AppIcon name="key-round" size={17} />
                                </span>
                                <span className="adm-action-text">
                                    <strong>Reset or Unlock Access</strong>
                                    <small>Clear lockouts &amp; issue temporary passwords</small>
                                </span>
                                <AppIcon name="chevron-right" size={16} className="adm-action-arrow" />
                            </Link>

                            <Link href="/admin/reports" className="adm-action-tile">
                                <span className="adm-action-icon adm-icon-sky" aria-hidden="true">
                                    <AppIcon name="shield-check" size={17} />
                                </span>
                                <span className="adm-action-text">
                                    <strong>Full Audit Log</strong>
                                    <small>Filter events by action, actor, or date</small>
                                </span>
                                <AppIcon name="chevron-right" size={16} className="adm-action-arrow" />
                            </Link>
                        </div>
                    </section>
                </div>
            </div>
        </div>
    );
}
