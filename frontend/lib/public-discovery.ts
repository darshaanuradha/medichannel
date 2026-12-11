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

export interface PublicFeedbackItem {
  id: number;
  doctorId: number;
  doctorName: string;
  specialisationName: string;
  rating: number;
  comment: string | null;
  createdAt: string;
}

export interface PublicFeedbackPage {
  content: PublicFeedbackItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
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
    if (!isValidCalendarIsoDate(date)) {
      return { error: "Date filter must be a valid YYYY-MM-DD calendar date" };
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

export function shiftIsoDate(isoDate: string, daysOffset: number): string {
  const parts = isoDate.split("-").map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) {
    return isoDate;
  }
  const shifted = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2] + daysOffset));
  return shifted.toISOString().slice(0, 10);
}

export function getColomboIsoDate(daysOffset = 0): string {
  const now = new Date();
  const colomboToday = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Colombo",
  }).format(now);
  if (daysOffset === 0) {
    return colomboToday;
  }
  return shiftIsoDate(colomboToday, daysOffset);
}

export function formatFriendlySessionDate(
  isoDate: string,
  todayIso?: string,
): {
  label: string;
  relativeTag: "Today" | "Tomorrow" | null;
} {
  const tomorrowIso = todayIso ? shiftIsoDate(todayIso, 1) : "";
  const relativeTag =
    todayIso && isoDate === todayIso
      ? "Today"
      : tomorrowIso && isoDate === tomorrowIso
        ? "Tomorrow"
        : null;

  const parts = isoDate.split("-").map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) {
    return { label: isoDate, relativeTag };
  }
  const dateObj = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2], 12, 0, 0));
  const label = new Intl.DateTimeFormat("en-US", {
    weekday: "short",
    month: "short",
    day: "numeric",
    timeZone: "UTC",
  }).format(dateObj);

  return { label, relativeTag };
}

function isValidCalendarIsoDate(value: string): boolean {
  if (!ISO_DATE_PATTERN.test(value)) {
    return false;
  }
  const [year, month, day] = value.split("-").map(Number);
  if (month < 1 || month > 12 || day < 1 || day > 31) {
    return false;
  }
  const probe = new Date(Date.UTC(year, month - 1, day));
  return probe.getUTCFullYear() === year
    && probe.getUTCMonth() === month - 1
    && probe.getUTCDate() === day;
}

export function formatDoctorDisplayName(name: string): string {
  const trimmed = name.trim();
  if (!trimmed) {
    return "Doctor";
  }
  return /^(dr\.?|prof\.?)\s+/i.test(trimmed) ? trimmed : `Dr. ${trimmed}`;
}

export function formatRoomLabel(roomNumber: string): string {
  const trimmed = roomNumber.trim();
  if (!trimmed) {
    return "";
  }
  return /^room\b/i.test(trimmed) ? trimmed : `Room ${trimmed}`;
}

export function getDoctorInitials(displayName: string): string {
  const cleaned = displayName
    .replace(/^(dr\.?|prof\.?|mr\.?|ms\.?|mrs\.?)\s+/i, "")
    .trim();
  const words = cleaned.split(/\s+/).filter(Boolean);
  if (words.length === 0) return "DR";
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return `${words[0][0]}${words[words.length - 1][0]}`.toUpperCase();
}
