import { describe, expect, it } from "vitest";
import {
  extractRegistrationPayload,
  isValidPastDateOfBirth,
  meetsPasswordPolicy,
  sanitizeFieldErrors,
  validateRegistrationFields,
} from "@/lib/registration-validation";
import type { RegistrationPayload } from "@/lib/registration-validation";

const BASE_VALID: RegistrationPayload = {
  fullName: "Synthetic Patient",
  nic: "912345678V",
  dateOfBirth: "1991-05-14",
  gender: "FEMALE",
  phone: "0771234567",
  email: "synthetic.patient@example.invalid",
  address: "123 Synthetic Road, Colombo",
  password: "Synthetic-Password1",
};

const FIXED_TODAY_COLOMBO = "2026-12-01";

describe("registration validation", () => {
  it("accepts a complete valid CUSTOMER registration payload", () => {
    expect(validateRegistrationFields(BASE_VALID, FIXED_TODAY_COLOMBO)).toEqual({});
  });

  it.each(["912345678V", "912345678v", "912345678X", "912345678x", "199123456789"])(
    "accepts valid Sri Lankan NIC %s",
    (nic) => {
      const errors = validateRegistrationFields({ ...BASE_VALID, nic }, FIXED_TODAY_COLOMBO);
      expect(errors.nic).toBeUndefined();
    },
  );

  it.each(["12345678V", "912345678Z", "12345678901", "1234567890123", "12345678901V"])(
    "rejects invalid Sri Lankan NIC %s",
    (nic) => {
      const errors = validateRegistrationFields({ ...BASE_VALID, nic }, FIXED_TODAY_COLOMBO);
      expect(errors.nic).toBe("NIC must be 9 digits followed by V or X, or 12 digits");
    },
  );

  it.each(["0701234567", "0712345678", "0779876543", "0780000000"])(
    "accepts valid Sri Lankan mobile phone %s",
    (phone) => {
      const errors = validateRegistrationFields({ ...BASE_VALID, phone }, FIXED_TODAY_COLOMBO);
      expect(errors.phone).toBeUndefined();
    },
  );

  it.each(["0112345678", "071234567", "07123456789", "+94771234567", "07A1234567"])(
    "rejects invalid mobile phone %s",
    (phone) => {
      const errors = validateRegistrationFields({ ...BASE_VALID, phone }, FIXED_TODAY_COLOMBO);
      expect(errors.phone).toBe("Phone number must be in the format 07XXXXXXXX");
    },
  );

  it("enforces calendar validity and Asia/Colombo past date boundaries for dateOfBirth", () => {
    expect(isValidPastDateOfBirth("2024-02-29", FIXED_TODAY_COLOMBO)).toBe(true);
    expect(isValidPastDateOfBirth("2026-11-30", FIXED_TODAY_COLOMBO)).toBe(true);
    expect(isValidPastDateOfBirth("1900-01-01", FIXED_TODAY_COLOMBO)).toBe(true);

    expect(isValidPastDateOfBirth("2023-02-29", FIXED_TODAY_COLOMBO)).toBe(false);
    expect(isValidPastDateOfBirth("2024-02-30", FIXED_TODAY_COLOMBO)).toBe(false);
    expect(isValidPastDateOfBirth("2026-12-01", FIXED_TODAY_COLOMBO)).toBe(false);
    expect(isValidPastDateOfBirth("2026-12-02", FIXED_TODAY_COLOMBO)).toBe(false);
    expect(isValidPastDateOfBirth("1899-12-31", FIXED_TODAY_COLOMBO)).toBe(false);
  });

  it("enforces password complexity without trimming", () => {
    expect(meetsPasswordPolicy("Aa1!bcde")).toBe(true);
    expect(meetsPasswordPolicy(" Aa1bcde")).toBe(true);
    expect(meetsPasswordPolicy("Aa1!bcd")).toBe(false);
    expect(meetsPasswordPolicy("1234567!")).toBe(false);
    expect(meetsPasswordPolicy("Abcdefg!")).toBe(false);
    expect(meetsPasswordPolicy("Abcdefg1")).toBe(false);
  });

  it("extracts only the 8 allowed fields and normalizes NIC and gender", () => {
    const extracted = extractRegistrationPayload({
      ...BASE_VALID,
      fullName: "  Synthetic Patient  ",
      nic: "  912345678v  ",
      gender: "  female ",
      role: "ADMIN",
      extra: "ignored",
    });

    expect(extracted).toEqual({
      ...BASE_VALID,
      nic: "912345678V",
      gender: "FEMALE",
    });
    expect(extracted).not.toHaveProperty("role");
    expect(extracted).not.toHaveProperty("extra");
  });

  it("sanitizes field errors to known registration fields only", () => {
    expect(sanitizeFieldErrors({
      nic: "  Invalid NIC  ",
      phone: "Invalid phone",
      unknown: "Should not leak",
      email: "",
    })).toEqual({
      nic: "Invalid NIC",
      phone: "Invalid phone",
    });
  });
});
