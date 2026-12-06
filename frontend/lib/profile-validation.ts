import {
  getTodayInColombo,
  isValidPastDateOfBirth,
  REGISTRATION_GENDERS,
} from "@/lib/registration-validation";

export interface CustomerProfile {
  fullName: string;
  nic: string;
  dateOfBirth: string;
  gender: string;
  phone: string;
  email: string;
  address: string;
}

export const PROFILE_FIELD_NAMES = [
  "fullName",
  "nic",
  "dateOfBirth",
  "gender",
  "phone",
  "email",
  "address",
] as const;

export type ProfileFieldName = (typeof PROFILE_FIELD_NAMES)[number];

export type ProfileFieldErrors = Partial<Record<ProfileFieldName, string>>;

const NIC_PATTERN = /^([0-9]{9}[VvXx]|[0-9]{12})$/;
const PHONE_PATTERN = /^07[0-9]{8}$/;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const GENDER_SET = new Set<string>(REGISTRATION_GENDERS);

export function validateProfileFields(
  values: CustomerProfile,
  todayInColombo: string = getTodayInColombo(),
): ProfileFieldErrors {
  const errors: ProfileFieldErrors = {};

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

  return errors;
}

export function extractProfilePayload(value: unknown): CustomerProfile | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }

  const record = value as Record<string, unknown>;
  for (const field of PROFILE_FIELD_NAMES) {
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
  };
}

export function isCustomerProfile(value: unknown): value is CustomerProfile {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  const record = value as Record<string, unknown>;
  return PROFILE_FIELD_NAMES.every((field) => typeof record[field] === "string");
}

export function sanitizeProfileFieldErrors(
  value: unknown,
): ProfileFieldErrors | undefined {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return undefined;
  }

  const record = value as Record<string, unknown>;
  const sanitized: ProfileFieldErrors = {};
  let hasEntries = false;

  for (const field of PROFILE_FIELD_NAMES) {
    const candidate = record[field];
    if (typeof candidate === "string" && candidate.trim().length > 0) {
      sanitized[field] = candidate.trim();
      hasEntries = true;
    }
  }

  return hasEntries ? sanitized : undefined;
}
