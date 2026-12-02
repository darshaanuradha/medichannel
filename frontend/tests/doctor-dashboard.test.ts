import { describe, expect, it } from "vitest";
import { clinicDate, summarizeSessions } from "@/lib/doctor-dashboard";
import type { DoctorSession, PageResponse } from "@/lib/doctor-schedule";

function session(id: number, sessionDate: string, status: string): DoctorSession {
  return {
    id,
    sessionDate,
    startTime: "09:00:00",
    sessionType: "physical",
    maxPatients: 10,
    currentAppointmentNumber: 0,
    status,
  };
}

function page(content: DoctorSession[], totalElements = content.length): PageResponse<DoctorSession> {
  return { content, page: 0, size: 50, totalElements, totalPages: 1 };
}

describe("clinicDate", () => {
  it("uses the Asia/Colombo calendar date, not the UTC date", () => {
    // 2032-06-01 20:00 UTC is already 2032-06-02 01:30 in Colombo.
    expect(clinicDate(new Date("2032-06-01T20:00:00Z"))).toBe("2032-06-02");
  });
});

describe("summarizeSessions", () => {
  it("counts today, upcoming scheduled and completed sessions from real data", () => {
    const summary = summarizeSessions(
      page([
        session(1, "2032-06-02", "scheduled"),
        session(2, "2032-06-03", "scheduled"),
        session(3, "2032-06-01", "completed"),
        session(4, "2032-05-30", "scheduled"),
        session(5, "2032-06-02", "cancelled"),
      ]),
      "2032-06-02",
    );

    expect(summary.assigned).toBe(5);
    expect(summary.today.map((s) => s.id)).toEqual([1, 5]);
    expect(summary.upcoming).toBe(2);
    expect(summary.completed).toBe(1);
    expect(summary.partial).toBe(false);
  });

  it("flags partial data when the page does not hold every session", () => {
    const summary = summarizeSessions(
      page([session(1, "2032-06-02", "scheduled")], 80),
      "2032-06-02",
    );

    expect(summary.assigned).toBe(80);
    expect(summary.partial).toBe(true);
  });
});
