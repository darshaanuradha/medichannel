import type { DoctorSession, PageResponse } from "@/lib/doctor-schedule";

export interface DoctorDashboardSummary {
    assigned: number;
    today: DoctorSession[];
    upcoming: number;
    completed: number;
    // True when the loaded page does not hold every session the doctor has.
    partial: boolean;
}

// Calendar date (YYYY-MM-DD) in the clinic timezone, Asia/Colombo (BR-11).
export function clinicDate(now: Date): string {
    return new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Colombo",
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
    }).format(now);
}

export function summarizeSessions(
    page: PageResponse<DoctorSession>,
    today: string,
): DoctorDashboardSummary {
    const sessions = page.content;
    return {
        assigned: page.totalElements,
        today: sessions.filter((session) => session.sessionDate === today),
        upcoming: sessions.filter((session) => {
            const status = session.status.toUpperCase();
            return (status === "SCHEDULED" || status === "OPEN") && session.sessionDate >= today;
        }).length,
        completed: sessions.filter((session) => session.status.toUpperCase() === "COMPLETED").length,
        partial: page.totalElements > sessions.length,
    };
}
