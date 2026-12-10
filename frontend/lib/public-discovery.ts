export interface PublicSpecialisation {
  id: number;
  name: string;
  description: string | null;
}

export interface PublicNotice {
  id: number;
  title: string;
  content: string;
  publishedAt: string | null;
}

export interface PublicSessionSummary {
  id: number;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "PHYSICAL" | "ONLINE";
  roomNumber?: string;
  roomLocation?: string;
  fee: number;
  status: string;
  maxPatients: number;
  minutesPerPatient: number;
  delayMinutes: number;
  numbersRemaining: number;
  bookingOpen: boolean;
  bookingClosesAt: string;
}

export interface PublicDoctorDiscoveryItem {
  id: number;
  displayName: string;
  slmcNumber: string;
  specialisationId: number;
  specialisationName: string;
  qualifications: string | null;
  consultationFee: number;
  bio: string | null;
  sessions: PublicSessionSummary[];
}

export interface PublicDoctorSearchResponse {
  items: PublicDoctorDiscoveryItem[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface PublicSessionDetail {
  id: number;
  doctorId: number;
  doctorName: string;
  slmcNumber: string;
  specialisationId: number;
  specialisationName: string;
  qualifications: string | null;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: "PHYSICAL" | "ONLINE";
  roomNumber?: string;
  roomLocation?: string;
  fee: number;
  status: string;
  maxPatients: number;
  minutesPerPatient: number;
  delayMinutes: number;
  numbersRemaining: number;
  bookingOpen: boolean;
  bookingClosesAt: string;
}

export interface DoctorSearchFilters {
  name: string;
  specialisation: string;
  date: string;
  sessionType: "" | "PHYSICAL" | "ONLINE";
  sort: "name_asc" | "name_desc" | "fee_asc" | "fee_desc";
  page: number;
  size: number;
}

const ISO_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;
const ALLOWED_SESSION_TYPES = new Set(["PHYSICAL", "ONLINE"]);
const ALLOWED_SORTS = new Set(["name_asc", "name_desc", "fee_asc", "fee_desc"]);

export function sanitizeDoctorSearchQuery(
  searchParams: URLSearchParams,
): { params: URLSearchParams } | { error: string } {
  const params = new URLSearchParams();

  const name = searchParams.get("name")?.trim() ?? "";
  if (name.length > 100) {
    return { error: "Doctor name filter must be at most 100 characters" };
  }
  if (name) {
    params.set("name", name);
  }

  const specialisation = searchParams.get("specialisation")?.trim() ?? "";
  if (specialisation.length > 150) {
    return { error: "Specialisation filter must be at most 150 characters" };
  }
  if (specialisation) {
    params.set("specialisation", specialisation);
  }

  const date = searchParams.get("date")?.trim() ?? "";
  if (date) {
    if (!ISO_DATE_PATTERN.test(date)) {
      return { error: "Date filter must use YYYY-MM-DD format" };
    }
    params.set("date", date);
  }

  const sessionType = searchParams.get("sessionType")?.trim().toUpperCase() ?? "";
  if (sessionType) {
    if (!ALLOWED_SESSION_TYPES.has(sessionType)) {
      return { error: "Session type must be PHYSICAL or ONLINE" };
    }
    params.set("sessionType", sessionType);
  }

  const sort = searchParams.get("sort")?.trim().toLowerCase() ?? "";
  if (sort) {
    if (!ALLOWED_SORTS.has(sort)) {
      return { error: "Sort must be one of name_asc, name_desc, fee_asc, or fee_desc" };
    }
    params.set("sort", sort);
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

export function formatFeeLkr(amount: number): string {
  return `LKR ${amount.toLocaleString("en-LK", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

export function formatSessionTime(time: string): string {
  const [hoursRaw, minutesRaw] = time.split(":");
  const hours = Number(hoursRaw);
  if (Number.isNaN(hours) || minutesRaw === undefined) {
    return time;
  }
  const suffix = hours >= 12 ? "PM" : "AM";
  const displayHour = hours % 12 === 0 ? 12 : hours % 12;
  return `${displayHour}:${minutesRaw.slice(0, 2)} ${suffix}`;
}
