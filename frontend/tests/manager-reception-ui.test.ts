import { describe, expect, it } from "vitest";
import {
    initialNowServingBySessionId,
    type ManagerSession,
} from "@/lib/manager-api";

function session(id: number, currentAppointmentNumber: number): ManagerSession {
    return {
        id,
        doctorId: 1,
        doctorName: "Dr Test",
        specialisationName: "Cardiology",
        roomId: 1,
        roomNumber: "R-101",
        sessionDate: "2032-06-01",
        startTime: "09:00:00",
        endTime: "12:00:00",
        sessionType: "PHYSICAL",
        minutesPerPatient: 15,
        maxPatients: 12,
        fee: 3500,
        bookedCount: 6,
        status: "IN_PROGRESS",
        delayMinutes: 0,
        currentAppointmentNumber,
    };
}

describe("manager reception live queue initialization", () => {
    it("uses the session's current token before any realtime event arrives", () => {
        expect(initialNowServingBySessionId([
            session(10, 4),
            session(11, 0),
            session(12, 8),
        ])).toEqual({
            10: 4,
            12: 8,
        });
    });
});
