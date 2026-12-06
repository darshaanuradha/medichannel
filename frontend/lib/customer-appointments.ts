export interface CustomerAppointmentSummary {
  appointmentId: number;
  bookingReference: string;
  sessionId: number;
  doctorId: number;
  doctorName: string;
  specialisationName: string;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "PHYSICAL" | "ONLINE";
  roomNumber?: string;
  roomLocation?: string;
  appointmentNumber: number;
  estimatedTime: string;
  estimatedDateTime: string;
  fee: number;
  status: "BOOKED" | "ARRIVED" | "IN_CONSULTATION" | "COMPLETED" | "CANCELLED" | "NO_SHOW";
  paymentStatus: string;
  sessionStatus: "SCHEDULED" | "OPEN" | "IN_PROGRESS" | "COMPLETED" | "CANCELLED";
  delayMinutes: number;
  nowServingNumber?: number;
  patientsAhead?: number;
  bookedAt: string;
  cancelledAt?: string;
}

export interface CustomerAppointmentPage {
  items: CustomerAppointmentSummary[];
  view: "upcoming" | "past" | "all";
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
  totalAppointmentsCount: number;
  upcomingCount: number;
  completedCount: number;
  distinctDoctorsCount: number;
}

export interface CustomerAppointmentDetail extends CustomerAppointmentSummary {
  slmcNumber: string;
  qualifications: string | null;
  reason: string;
}

export interface AppointmentCancellationResponse {
  appointmentId: number;
  bookingReference: string;
  sessionId: number;
  appointmentNumber: number;
  status: string;
  paymentStatus: string;
  cancelledAt: string;
}

const ALLOWED_VIEWS = new Set(["upcoming", "past", "all"]);

export function sanitizeAppointmentHistoryQuery(
  searchParams: URLSearchParams,
): { params: URLSearchParams } | { error: string } {
  const params = new URLSearchParams();

  const view = searchParams.get("view")?.trim().toLowerCase() ?? "";
  if (view) {
    if (!ALLOWED_VIEWS.has(view)) {
      return { error: "View must be upcoming, past, or all" };
    }
    params.set("view", view);
  }

  const pageRaw = searchParams.get("page")?.trim() ?? "";
  if (pageRaw) {
    if (!/^\d+$/.test(pageRaw)) {
      return { error: "Page index must be 0 or greater" };
    }
    params.set("page", pageRaw);
  }

  const sizeRaw = searchParams.get("size")?.trim() ?? "";
  if (sizeRaw) {
    if (!/^[1-9]\d*$/.test(sizeRaw) || Number(sizeRaw) > 50) {
      return { error: "Page size must be between 1 and 50" };
    }
    params.set("size", sizeRaw);
  }

  return { params };
}
