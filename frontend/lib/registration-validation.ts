export const REGISTRATION_GENDERS = ["MALE", "FEMALE", "OTHER"] as const;

export type RegistrationGender = (typeof REGISTRATION_GENDERS)[number];

export interface RegistrationPayload {
  fullName: string;
  nic: string;
  dateOfBirth: string;
  gender: string;
  phone: string;
  email: string;
  address: string;
  password: string;
}

export const REGISTRATION_FIELD_NAMES = [
  "fullName",
  "nic",
  "dateOfBirth",
  "gender",
  "phone",
  "email",
  "address",
  "password",
] as const;

export type RegistrationFieldName = (typeof REGISTRATION_FIELD_NAMES)[number];

export type RegistrationFieldErrors = Partial<Record<RegistrationFieldName, string>>;

const NIC_PATTERN = /^([0-9]{9}[VvXx]|[0-9]{12})$/;
const PHONE_PATTERN = /^07[0-9]{8}$/;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const ISO_DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const EARLIEST_DATE_OF_BIRTH = "1900-01-01";
const GENDER_SET = new Set<string>(REGISTRATION_GENDERS);

export function meetsPasswordPolicy(password: string): boolean {
  const codePoints = Array.from(password);
  return codePoints.length >= 8
    && /\p{L}/u.test(password)
    && /\p{N}/u.test(password)
    && /[^\p{L}\p{N}]/u.test(password);
}

export function getTodayInColombo(now: Date = new Date()): string {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Colombo",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  return formatter.format(now);
}

export function isValidPastDateOfBirth(
  value: string,
  todayInColombo: string = getTodayInColombo(),
): boolean {
  const match = ISO_DATE_PATTERN.exec(value);
  if (!match) {
    return false;
  }

  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const utcDate = new Date(Date.UTC(year, month - 1, day));
  if (
    utcDate.getUTCFullYear() !== year
    || utcDate.getUTCMonth() !== month - 1
    || utcDate.getUTCDate() !== day
  ) {
    return false;
  }

  return value >= EARLIEST_DATE_OF_BIRTH && value < todayInColombo;
}

export function validateRegistrationFields(
  values: RegistrationPayload,
  todayInColombo: string = getTodayInColombo(),
): RegistrationFieldErrors {
  const errors: RegistrationFieldErrors = {};

  const fullName = values.fullName.trim();
  if (!fullName) {
    errors.fullName = "Full name is required";
  } else if (fullName.length < 2 || fullName.length > 150) {
    errors.fullName = "Full name must be between 2 and 150 characters";
  }

  const nic = values.nic.trim();
  if (!nic) {
    errors.nic = "NIC is required";
  } else if (!NIC_PATTERN.test(nic)) {
    errors.nic = "NIC must be 9 digits followed by V or X, or 12 digits";
  }

  const dateOfBirth = values.dateOfBirth.trim();
  if (!dateOfBirth) {
    errors.dateOfBirth = "Date of birth is required";
  } else if (!isValidPastDateOfBirth(dateOfBirth, todayInColombo)) {
    errors.dateOfBirth = "Date of birth must be a valid past date in YYYY-MM-DD format";
  }

  const gender = values.gender.trim().toUpperCase();
  if (!gender) {
    errors.gender = "Gender is required";
  } else if (!GENDER_SET.has(gender)) {
    errors.gender = "Gender must be MALE, FEMALE, or OTHER";
  }

  const phone = values.phone.trim();
  if (!phone) {
    errors.phone = "Phone number is required";
  } else if (!PHONE_PATTERN.test(phone)) {
    errors.phone = "Phone number must be in the format 07XXXXXXXX";
  }

  const email = values.email.trim();
  if (!email) {
    errors.email = "Email is required";
  } else if (email.length > 254 || !EMAIL_PATTERN.test(email)) {
    errors.email = "Email must be valid";
  }

  const address = values.address.trim();
  if (!address) {
    errors.address = "Address is required";
  } else if (address.length < 5 || address.length > 500) {
    errors.address = "Address must be between 5 and 500 characters";
  }

  if (!values.password) {
    errors.password = "Password is required";
  } else if (!meetsPasswordPolicy(values.password)) {
    errors.password =
      "Password must be at least 8 characters and contain a letter, a number, and a symbol";
  }

  return errors;
}

export function extractRegistrationPayload(
  value: unknown,
): RegistrationPayload | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }

  const record = value as Record<string, unknown>;
  for (const field of REGISTRATION_FIELD_NAMES) {
    if (typeof record[field] !== "string") {
      return null;
    }
  }

  return {
    fullName: (record.fullName as string).trim(),
    nic: (record.nic as string).trim().toUpperCase(),
    dateOfBirth: (record.dateOfBirth as string).trim(),
    gender: (record.gender as string).trim().toUpperCase(),
    phone: (record.phone as string).trim(),
    email: (record.email as string).trim(),
    address: (record.address as string).trim(),
    password: record.password as string,
  };
}

export function sanitizeFieldErrors(
  value: unknown,
): RegistrationFieldErrors | undefined {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return undefined;
  }

  const record = value as Record<string, unknown>;
  const sanitized: RegistrationFieldErrors = {};
  let hasEntries = false;

  for (const field of REGISTRATION_FIELD_NAMES) {
    const candidate = record[field];
    if (typeof candidate === "string" && candidate.trim().length > 0) {
      sanitized[field] = candidate.trim();
      hasEntries = true;
    }
  }

  return hasEntries ? sanitized : undefined;
}
