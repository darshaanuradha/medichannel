"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import PageHeader from "@/components/common/PageHeader";
import StatCard from "@/components/common/StatCard";
import {
    extractManagerApiError,
    getDailyRevenueReport,
    getDoctorLoadReport,
    getOperationalSummaryReport,
    listDoctors,
    type ManagerDailyRevenueReport,
    type ManagerDoctor,
    type ManagerDoctorLoadReport,
    type ManagerOperationalSummaryReportResponse,
} from "@/lib/manager-api";

type ReportTab = "summary" | "revenue" | "doctorLoad";

const MAX_RANGE_DAYS = 366;

function getColomboToday(): string {
    return new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Colombo",
    }).format(new Date());
}

function shiftIsoDate(isoDate: string, deltaDays: number): string {
    const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
    if (!parts) {
        return isoDate;
    }
    const utcDate = new Date(
        Date.UTC(Number(parts[1]), Number(parts[2]) - 1, Number(parts[3]) + deltaDays),
    );
    return utcDate.toISOString().slice(0, 10);
}

function inclusiveDayCount(fromDate: string, toDate: string): number {
    const fromParts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(fromDate);
    const toParts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(toDate);
    if (!fromParts || !toParts) {
        return NaN;
    }
    const fromMs = Date.UTC(Number(fromParts[1]), Number(fromParts[2]) - 1, Number(fromParts[3]));
    const toMs = Date.UTC(Number(toParts[1]), Number(toParts[2]) - 1, Number(toParts[3]));
    return Math.round((toMs - fromMs) / 86_400_000) + 1;
}

function validateDateRange(fromDate: string, toDate: string): Record<string, string> {
    const errors: Record<string, string> = {};
    if (!fromDate) {
        errors.fromDate = "From date is required.";
    }
    if (!toDate) {
        errors.toDate = "To date is required.";
    }
    if (fromDate && toDate) {
        if (fromDate > toDate) {
            errors.fromDate = "From date must not be after to date.";
        } else if (inclusiveDayCount(fromDate, toDate) > MAX_RANGE_DAYS) {
            errors.fromDate = "Date range must not exceed 366 days.";
        }
    }
    return errors;
}

function formatLkr(amount: number): string {
    return `LKR ${amount.toLocaleString("en-LK", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })}`;
}

function utilizationBadgeClass(percent: number): string {
    if (percent >= 80) {
        return "!bg-emerald-50 !text-emerald-700";
    }
    if (percent >= 40) {
        return "";
    }
    return "!bg-slate-100 !text-slate-700";
}

function renderRatingStars(rating: number): string {
    const filled = Math.min(Math.max(Math.round(rating), 0), 5);
    return `${"★".repeat(filled)}${"☆".repeat(5 - filled)}`;
}

export default function ManagerReportsPanel() {
    const router = useRouter();
    const initialToDate = getColomboToday();
    const initialFromDate = shiftIsoDate(initialToDate, -6);

    const [activeTab, setActiveTab] = useState<ReportTab>("summary");
    const [fromDateInput, setFromDateInput] = useState(initialFromDate);
    const [toDateInput, setToDateInput] = useState(initialToDate);
    const [appliedFromDate, setAppliedFromDate] = useState(initialFromDate);
    const [appliedToDate, setAppliedToDate] = useState(initialToDate);
    const [doctorFilter, setDoctorFilter] = useState("");
    const [rangeFieldErrors, setRangeFieldErrors] = useState<Record<string, string>>({});
    const [refreshKey, setRefreshKey] = useState(0);

    const [doctors, setDoctors] = useState<ManagerDoctor[]>([]);
    const [revenueReport, setRevenueReport] = useState<ManagerDailyRevenueReport | null>(null);
    const [revenueLoading, setRevenueLoading] = useState(true);
    const [revenueError, setRevenueError] = useState("");

    const [doctorLoadReport, setDoctorLoadReport] = useState<ManagerDoctorLoadReport | null>(null);
    const [doctorLoadLoading, setDoctorLoadLoading] = useState(true);
    const [doctorLoadError, setDoctorLoadError] = useState("");

    const [summaryReport, setSummaryReport] =
        useState<ManagerOperationalSummaryReportResponse | null>(null);
    const [summaryLoading, setSummaryLoading] = useState(true);
    const [summaryError, setSummaryError] = useState("");

    const refreshReports = useCallback(() => {
        setRevenueLoading(true);
        setRevenueError("");
        setDoctorLoadLoading(true);
        setDoctorLoadError("");
        setSummaryLoading(true);
        setSummaryError("");
        setRefreshKey((current) => current + 1);
    }, []);

    useEffect(() => {
        let activeRequest = true;
        void listDoctors({ page: 0, size: 100 })
            .then((response) => {
                if (activeRequest) {
                    setDoctors(response.content);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(error);
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [router]);

    useEffect(() => {
        let activeRequest = true;

        void getDailyRevenueReport({
            fromDate: appliedFromDate,
            toDate: appliedToDate,
        })
            .then((report) => {
                if (activeRequest) {
                    setRevenueError("");
                    setRevenueReport(report);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Daily revenue report could not be loaded.",
                );
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                    return;
                }
                setRevenueError(info.message);
                if (Object.keys(info.fieldErrors).length > 0) {
                    setRangeFieldErrors(info.fieldErrors);
                }
            })
            .finally(() => {
                if (activeRequest) {
                    setRevenueLoading(false);
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [appliedFromDate, appliedToDate, refreshKey, router]);

    useEffect(() => {
        let activeRequest = true;

        void getDoctorLoadReport({
            fromDate: appliedFromDate,
            toDate: appliedToDate,
            doctorId: doctorFilter ? Number(doctorFilter) : undefined,
        })
            .then((report) => {
                if (activeRequest) {
                    setDoctorLoadError("");
                    setDoctorLoadReport(report);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Doctor load report could not be loaded.",
                );
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                    return;
                }
                setDoctorLoadError(info.message);
                if (Object.keys(info.fieldErrors).length > 0) {
                    setRangeFieldErrors(info.fieldErrors);
                }
            })
            .finally(() => {
                if (activeRequest) {
                    setDoctorLoadLoading(false);
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [appliedFromDate, appliedToDate, doctorFilter, refreshKey, router]);

    useEffect(() => {
        let activeRequest = true;

        void getOperationalSummaryReport({
            fromDate: appliedFromDate,
            toDate: appliedToDate,
        })
            .then((report) => {
                if (activeRequest) {
                    setSummaryError("");
                    setSummaryReport(report);
                }
            })
            .catch((error: unknown) => {
                if (!activeRequest) {
                    return;
                }
                const info = extractManagerApiError(
                    error,
                    "Operational summary report could not be loaded.",
                );
                if (info.unauthorized) {
                    router.replace("/login");
                    router.refresh();
                    return;
                }
                setSummaryError(info.message);
                if (Object.keys(info.fieldErrors).length > 0) {
                    setRangeFieldErrors(info.fieldErrors);
                }
            })
            .finally(() => {
                if (activeRequest) {
                    setSummaryLoading(false);
                }
            });

        return () => {
            activeRequest = false;
        };
    }, [appliedFromDate, appliedToDate, refreshKey, router]);

    function applyPreset(daysMinusOne: number) {
        const today = getColomboToday();
        const from = shiftIsoDate(today, -daysMinusOne);
        setFromDateInput(from);
        setToDateInput(today);
        setAppliedFromDate(from);
        setAppliedToDate(today);
        setRangeFieldErrors({});
    }

    function handleRangeSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        const errors = validateDateRange(fromDateInput, toDateInput);
        setRangeFieldErrors(errors);
        if (Object.keys(errors).length > 0) {
            return;
        }
        setAppliedFromDate(fromDateInput);
        setAppliedToDate(toDateInput);
    }

    return (
        <>
            <PageHeader
                title="Operational Reports"
                description="Review aggregate clinic revenue and doctor utilization in Asia/Colombo without patient or clinical exposure."
            />

            <section className="content-panel booking-panel" aria-labelledby="reports-range-heading">
                <div className="staff-list-header">
                    <div>
                        <h3 id="reports-range-heading">Date range (Asia/Colombo)</h3>
                        <p className="text-sm text-slate-500">
                            Select up to 366 inclusive days or apply a quick window preset.
                        </p>
                    </div>
                    <div className="flex flex-wrap gap-2">
                        <button
                            type="button"
                            className="booking-button"
                            onClick={() => applyPreset(0)}
                        >
                            Today
                        </button>
                        <button
                            type="button"
                            className="booking-button"
                            onClick={() => applyPreset(6)}
                        >
                            Last 7 Days
                        </button>
                        <button
                            type="button"
                            className="booking-button"
                            onClick={() => applyPreset(29)}
                        >
                            Last 30 Days
                        </button>
                    </div>
                </div>

                <form
                    className="grid gap-4 md:grid-cols-4 md:items-end"
                    onSubmit={handleRangeSubmit}
                    noValidate
                >
                    <div className="staff-create-field">
                        <label htmlFor="report-from-date">From date</label>
                        <input
                            id="report-from-date"
                            type="date"
                            value={fromDateInput}
                            onChange={(event) => {
                                setFromDateInput(event.target.value);
                                setRangeFieldErrors((current) => ({ ...current, fromDate: "" }));
                            }}
                            aria-invalid={Boolean(rangeFieldErrors.fromDate)}
                        />
                        {rangeFieldErrors.fromDate && (
                            <p className="staff-create-field-error">{rangeFieldErrors.fromDate}</p>
                        )}
                    </div>

                    <div className="staff-create-field">
                        <label htmlFor="report-to-date">To date</label>
                        <input
                            id="report-to-date"
                            type="date"
                            value={toDateInput}
                            onChange={(event) => {
                                setToDateInput(event.target.value);
                                setRangeFieldErrors((current) => ({ ...current, toDate: "" }));
                            }}
                            aria-invalid={Boolean(rangeFieldErrors.toDate)}
                        />
                        {rangeFieldErrors.toDate && (
                            <p className="staff-create-field-error">{rangeFieldErrors.toDate}</p>
                        )}
                    </div>

                    {activeTab === "doctorLoad" && (
                        <div className="staff-create-field">
                            <label htmlFor="report-doctor-filter">Doctor filter</label>
                            <select
                                id="report-doctor-filter"
                                value={doctorFilter}
                                onChange={(event) => setDoctorFilter(event.target.value)}
                            >
                                <option value="">All doctors</option>
                                {doctors.map((doctor) => (
                                    <option key={doctor.id} value={String(doctor.id)}>
                                        {doctor.displayName} ({doctor.specialisationName})
                                    </option>
                                ))}
                            </select>
                        </div>
                    )}

                    <div className="flex gap-2">
                        <button type="submit" className="primary-button">
                            Apply range
                        </button>
                    </div>
                </form>

                <div
                    role="tablist"
                    aria-label="Operational report views"
                    className="flex flex-wrap gap-2 border-t border-slate-200 pt-4"
                >
                    <button
                        type="button"
                        role="tab"
                        aria-selected={activeTab === "summary"}
                        className={
                            activeTab === "summary"
                                ? "booking-button booking-button-primary"
                                : "booking-button"
                        }
                        onClick={() => setActiveTab("summary")}
                    >
                        Operational Summary
                    </button>
                    <button
                        type="button"
                        role="tab"
                        aria-selected={activeTab === "revenue"}
                        className={
                            activeTab === "revenue"
                                ? "booking-button booking-button-primary"
                                : "booking-button"
                        }
                        onClick={() => setActiveTab("revenue")}
                    >
                        Daily Revenue
                    </button>
                    <button
                        type="button"
                        role="tab"
                        aria-selected={activeTab === "doctorLoad"}
                        className={
                            activeTab === "doctorLoad"
                                ? "booking-button booking-button-primary"
                                : "booking-button"
                        }
                        onClick={() => setActiveTab("doctorLoad")}
                    >
                        Doctor Load & Utilization
                    </button>
                </div>
            </section>

            {activeTab === "revenue" && (
                <section className="grid gap-5" aria-labelledby="daily-revenue-heading">
                    {revenueError && (
                        <div className="content-panel staff-list-error" role="alert">
                            <p>{revenueError}</p>
                            <button type="button" className="booking-button" onClick={refreshReports}>
                                Retry
                            </button>
                        </div>
                    )}

                    {revenueReport && (
                        <div className="stats-grid mt-6">
                            <StatCard
                                title="Paid Appointments"
                                value={revenueReport.totalPaidAppointments}
                                description={`${revenueReport.fromDate} to ${revenueReport.toDate}`}
                                icon="✓"
                            />
                            <StatCard
                                title="Total Revenue"
                                value={formatLkr(revenueReport.totalRevenue)}
                                description="Confirmed paid payments"
                                icon="▤"
                            />
                            <StatCard
                                title="Cash Revenue"
                                value={formatLkr(revenueReport.totalCashRevenue)}
                                description="Front-desk cash collections"
                                icon="◈"
                            />
                            <StatCard
                                title="Card Revenue"
                                value={formatLkr(revenueReport.totalCardRevenue)}
                                description="Card terminal collections"
                                icon="▣"
                            />
                        </div>
                    )}

                    <div className="content-panel booking-panel">
                        <h3 id="daily-revenue-heading">Daily revenue breakdown</h3>

                        {revenueLoading && (
                            <p className="staff-list-state" role="status">
                                Loading daily revenue report...
                            </p>
                        )}

                        {!revenueLoading &&
                            !revenueError &&
                            revenueReport &&
                            revenueReport.dailyBreakdown.length === 0 && (
                                <p className="booking-empty">
                                    No paid appointments were recorded between {revenueReport.fromDate} and{" "}
                                    {revenueReport.toDate}.
                                </p>
                            )}

                        {!revenueLoading && revenueReport && revenueReport.dailyBreakdown.length > 0 && (
                            <div className="staff-table-scroll">
                                <table className="staff-table">
                                    <caption className="staff-table-caption">
                                        Daily clinic revenue breakdown
                                    </caption>
                                    <thead>
                                        <tr>
                                            <th scope="col">Date</th>
                                            <th scope="col">Paid Appointments</th>
                                            <th scope="col">Cash Revenue</th>
                                            <th scope="col">Card Revenue</th>
                                            <th scope="col">Total Revenue</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {revenueReport.dailyBreakdown.map((row) => (
                                            <tr key={row.date}>
                                                <td data-label="Date" className="font-semibold">
                                                    {row.date}
                                                </td>
                                                <td data-label="Paid Appointments">
                                                    {row.paidAppointmentsCount}
                                                </td>
                                                <td data-label="Cash Revenue">
                                                    {formatLkr(row.cashRevenue)}
                                                </td>
                                                <td data-label="Card Revenue">
                                                    {formatLkr(row.cardRevenue)}
                                                </td>
                                                <td data-label="Total Revenue" className="font-semibold">
                                                    {formatLkr(row.totalRevenue)}
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            </div>
                        )}
                    </div>
                </section>
            )}

            {activeTab === "doctorLoad" && (
                <section className="content-panel booking-panel" aria-labelledby="doctor-load-heading">
                    <div className="booking-section-heading">
                        <h3 id="doctor-load-heading">Doctor load & utilization</h3>
                        <p>
                            Session counts, capacity, outcomes, and utilization across non-cancelled sessions.
                        </p>
                    </div>

                    {doctorLoadError && (
                        <div className="staff-list-error" role="alert">
                            <p>{doctorLoadError}</p>
                            <button type="button" className="booking-button" onClick={refreshReports}>
                                Retry
                            </button>
                        </div>
                    )}

                    {doctorLoadLoading && (
                        <p className="staff-list-state" role="status">
                            Loading doctor load report...
                        </p>
                    )}

                    {!doctorLoadLoading &&
                        !doctorLoadError &&
                        doctorLoadReport &&
                        doctorLoadReport.items.length === 0 && (
                            <p className="booking-empty">
                                No non-cancelled sessions found between {doctorLoadReport.fromDate} and{" "}
                                {doctorLoadReport.toDate}.
                            </p>
                        )}

                    {!doctorLoadLoading && doctorLoadReport && doctorLoadReport.items.length > 0 && (
                        <div className="staff-table-scroll">
                            <table className="staff-table">
                                <caption className="staff-table-caption">
                                    Doctor load and utilization summary
                                </caption>
                                <thead>
                                    <tr>
                                        <th scope="col">Doctor</th>
                                        <th scope="col">Specialisation</th>
                                        <th scope="col">Sessions</th>
                                        <th scope="col">Capacity</th>
                                        <th scope="col">Booked</th>
                                        <th scope="col">Completed</th>
                                        <th scope="col">No-show</th>
                                        <th scope="col">Utilization</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {doctorLoadReport.items.map((item) => {
                                        const clampedPercent = Math.min(
                                            Math.max(item.utilizationPercentage, 0),
                                            100,
                                        );
                                        return (
                                            <tr key={item.doctorId}>
                                                <td data-label="Doctor" className="font-semibold">
                                                    {item.doctorName}
                                                </td>
                                                <td data-label="Specialisation">
                                                    {item.specialisationName}
                                                </td>
                                                <td data-label="Sessions">{item.sessionCount}</td>
                                                <td data-label="Capacity">{item.totalCapacity}</td>
                                                <td data-label="Booked">{item.bookedCount}</td>
                                                <td data-label="Completed">{item.completedCount}</td>
                                                <td data-label="No-show">{item.noShowCount}</td>
                                                <td data-label="Utilization">
                                                    <div className="flex items-center gap-3">
                                                        <div
                                                            className="h-2 w-24 overflow-hidden rounded-full bg-slate-200"
                                                            aria-hidden="true"
                                                        >
                                                            <div
                                                                className="h-full rounded-full bg-blue-600"
                                                                style={{ width: `${clampedPercent}%` }}
                                                            />
                                                        </div>
                                                        <span
                                                            className={`booking-status ${utilizationBadgeClass(
                                                                item.utilizationPercentage,
                                                            )}`}
                                                        >
                                                            {item.utilizationPercentage.toFixed(2)}%
                                                        </span>
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>
                    )}
                </section>
            )}

            {activeTab === "summary" && (
                <section className="grid gap-5" aria-labelledby="operational-summary-heading">
                    {summaryError && (
                        <div className="content-panel staff-list-error" role="alert">
                            <p>{summaryError}</p>
                            <button type="button" className="booking-button" onClick={refreshReports}>
                                Retry
                            </button>
                        </div>
                    )}

                    {summaryReport && (
                        <div className="stats-grid mt-6">
                            <StatCard
                                title="No-Show Rate"
                                value={`${summaryReport.noShowRate.noShowRatePercentage.toFixed(2)}%`}
                                description={`${summaryReport.noShowRate.noShowCount} no-shows / ${summaryReport.noShowRate.totalEligibleAppointments} eligible`}
                                icon="◷"
                            />
                            <StatCard
                                title="Physical Split"
                                value={`${summaryReport.modeSplit.physicalSessionPercentage.toFixed(2)}%`}
                                description={`${summaryReport.modeSplit.physicalSessionCount} sessions · ${summaryReport.modeSplit.physicalBookingCount} bookings (${summaryReport.modeSplit.physicalBookingPercentage.toFixed(2)}%)`}
                                icon="◫"
                            />
                            <StatCard
                                title="Online Split"
                                value={`${summaryReport.modeSplit.onlineSessionPercentage.toFixed(2)}%`}
                                description={`${summaryReport.modeSplit.onlineSessionCount} sessions · ${summaryReport.modeSplit.onlineBookingCount} bookings (${summaryReport.modeSplit.onlineBookingPercentage.toFixed(2)}%)`}
                                icon="◈"
                            />
                            <StatCard
                                title="Top Doctors Ranked"
                                value={summaryReport.topDoctors.length}
                                description={`${summaryReport.fromDate} to ${summaryReport.toDate}`}
                                icon="⚕"
                            />
                        </div>
                    )}

                    <div className="content-panel booking-panel">
                        <h3 id="operational-summary-heading">Appointments per day</h3>

                        {summaryLoading && (
                            <p className="staff-list-state" role="status">
                                Loading operational summary...
                            </p>
                        )}

                        {!summaryLoading &&
                            !summaryError &&
                            summaryReport &&
                            summaryReport.appointmentsPerDay.length === 0 && (
                                <p className="booking-empty">
                                    No appointments were recorded between {summaryReport.fromDate} and{" "}
                                    {summaryReport.toDate}.
                                </p>
                            )}

                        {!summaryLoading &&
                            summaryReport &&
                            summaryReport.appointmentsPerDay.length > 0 && (
                                <div className="staff-table-scroll">
                                    <table className="staff-table">
                                        <caption className="staff-table-caption">
                                            Daily appointments breakdown
                                        </caption>
                                        <thead>
                                            <tr>
                                                <th scope="col">Date</th>
                                                <th scope="col">Total Appointments</th>
                                                <th scope="col">Completed</th>
                                                <th scope="col">Cancelled</th>
                                                <th scope="col">No-show</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {summaryReport.appointmentsPerDay.map((row) => (
                                                <tr key={row.date}>
                                                    <td data-label="Date" className="font-semibold">
                                                        {row.date}
                                                    </td>
                                                    <td data-label="Total Appointments">
                                                        {row.totalAppointments}
                                                    </td>
                                                    <td data-label="Completed">{row.completedCount}</td>
                                                    <td data-label="Cancelled">{row.cancelledCount}</td>
                                                    <td data-label="No-show">{row.noShowCount}</td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                            )}
                    </div>

                    <div className="content-panel booking-panel">
                        <h3>Top doctors ranking</h3>

                        {!summaryLoading &&
                            !summaryError &&
                            summaryReport &&
                            summaryReport.topDoctors.length === 0 && (
                                <p className="booking-empty">
                                    No non-cancelled doctor activity found in this date range.
                                </p>
                            )}

                        {!summaryLoading && summaryReport && summaryReport.topDoctors.length > 0 && (
                            <div className="staff-table-scroll">
                                <table className="staff-table">
                                    <caption className="staff-table-caption">
                                        Top doctors ranking
                                    </caption>
                                    <thead>
                                        <tr>
                                            <th scope="col">Doctor</th>
                                            <th scope="col">Specialisation</th>
                                            <th scope="col">Appointments</th>
                                            <th scope="col">Completed</th>
                                            <th scope="col">Revenue</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {summaryReport.topDoctors.map((doctor) => (
                                            <tr key={doctor.doctorId}>
                                                <td data-label="Doctor" className="font-semibold">
                                                    {doctor.doctorName}
                                                </td>
                                                <td data-label="Specialisation">
                                                    {doctor.specialisationName}
                                                </td>
                                                <td data-label="Appointments">{doctor.appointmentCount}</td>
                                                <td data-label="Completed">{doctor.completedCount}</td>
                                                <td data-label="Revenue" className="font-semibold">
                                                    {formatLkr(doctor.revenue)}
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            </div>
                        )}
                    </div>

                    <div className="content-panel booking-panel">
                        <h3>Average rating per doctor (approved feedback)</h3>

                        {!summaryLoading &&
                            !summaryError &&
                            summaryReport &&
                            summaryReport.doctorRatings.length === 0 && (
                                <p className="booking-empty">
                                    No doctor rating data available for the selected range.
                                </p>
                            )}

                        {!summaryLoading &&
                            summaryReport &&
                            summaryReport.doctorRatings.length > 0 && (
                                <div className="staff-table-scroll">
                                    <table className="staff-table">
                                        <caption className="staff-table-caption">
                                            Average approved rating per doctor
                                        </caption>
                                        <thead>
                                            <tr>
                                                <th scope="col">Doctor</th>
                                                <th scope="col">Specialisation</th>
                                                <th scope="col">Approved Reviews</th>
                                                <th scope="col">Average Rating</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {summaryReport.doctorRatings.map((item) => (
                                                <tr key={item.doctorId}>
                                                    <td data-label="Doctor" className="font-semibold">
                                                        {item.doctorName}
                                                    </td>
                                                    <td data-label="Specialisation">
                                                        {item.specialisationName}
                                                    </td>
                                                    <td data-label="Approved Reviews">
                                                        {item.approvedReviewCount}
                                                    </td>
                                                    <td data-label="Average Rating">
                                                        <span className="font-semibold text-amber-600">
                                                            {renderRatingStars(item.averageRating)}
                                                        </span>{" "}
                                                        <span className="text-xs font-semibold text-slate-700">
                                                            ({item.averageRating.toFixed(2)} / 5.00)
                                                        </span>
                                                    </td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                            )}
                    </div>
                </section>
            )}
        </>
    );
}
