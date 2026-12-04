"use client";

import Link from "next/link";
import { useState } from "react";
import type { FormEvent } from "react";
import { AuthRequestError, submitAuthRequest } from "@/lib/auth-client";
import {
  getTodayInColombo,
  sanitizeFieldErrors,
  validateRegistrationFields,
} from "@/lib/registration-validation";
import type {
  RegistrationFieldErrors,
  RegistrationFieldName,
  RegistrationPayload,
} from "@/lib/registration-validation";

const INITIAL_VALUES: RegistrationPayload = {
  fullName: "",
  nic: "",
  dateOfBirth: "",
  gender: "",
  phone: "",
  email: "",
  address: "",
  password: "",
};

export default function RegisterPage() {
  const [values, setValues] = useState<RegistrationPayload>(INITIAL_VALUES);
  const [fieldErrors, setFieldErrors] = useState<RegistrationFieldErrors>({});
  const [error, setError] = useState("");
  const [success, setSuccess] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  const maxDateOfBirth = getTodayInColombo();

  function handleFieldChange(field: RegistrationFieldName, nextValue: string) {
    setValues((current) => ({ ...current, [field]: nextValue }));
    if (fieldErrors[field]) {
      setFieldErrors((current) => {
        const updated = { ...current };
        delete updated[field];
        return updated;
      });
    }
    if (error) {
      setError("");
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSuccess(false);

    const clientErrors = validateRegistrationFields(values, maxDateOfBirth);
    if (Object.keys(clientErrors).length > 0) {
      setFieldErrors(clientErrors);
      setError("Please correct the highlighted fields and try again.");
      return;
    }

    setFieldErrors({});
    setSubmitting(true);
    try {
      await submitAuthRequest("register", {
        fullName: values.fullName.trim(),
        nic: values.nic.trim().toUpperCase(),
        dateOfBirth: values.dateOfBirth.trim(),
        gender: values.gender.trim().toUpperCase(),
        phone: values.phone.trim(),
        email: values.email.trim(),
        address: values.address.trim(),
        password: values.password,
      });
      setValues(INITIAL_VALUES);
      setFieldErrors({});
      setSuccess(true);
    } catch (requestError) {
      if (requestError instanceof AuthRequestError) {
        const serverFieldErrors = sanitizeFieldErrors(requestError.fieldErrors);
        if (serverFieldErrors) {
          setFieldErrors(serverFieldErrors);
        }
        setError(requestError.message);
      } else {
        setError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to create the account. Please try again.",
        );
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <>
      <h2>Create Account</h2>
      <p className="auth-description">
        Register your MediChannel patient account to book appointments and manage consultations.
      </p>

      {success ? (
        <p className="auth-success" role="status">
          Account created.{" "}
          <Link href="/login">Sign in to continue.</Link>
        </p>
      ) : (
        <form className="auth-form" onSubmit={handleSubmit} noValidate>
          <div className="auth-field">
            <label htmlFor="register-full-name">Full Name</label>
            <input
              id="register-full-name"
              name="fullName"
              type="text"
              autoComplete="name"
              required
              maxLength={150}
              value={values.fullName}
              onChange={(event) => handleFieldChange("fullName", event.target.value)}
              aria-invalid={Boolean(fieldErrors.fullName)}
              aria-describedby={fieldErrors.fullName ? "register-full-name-error" : undefined}
              className={fieldErrors.fullName ? "input-invalid" : undefined}
            />
            {fieldErrors.fullName && (
              <p id="register-full-name-error" className="auth-field-error" role="alert">
                {fieldErrors.fullName}
              </p>
            )}
          </div>

          <div className="auth-row">
            <div className="auth-field">
              <label htmlFor="register-nic">NIC</label>
              <input
                id="register-nic"
                name="nic"
                type="text"
                placeholder="912345678V or 199123456789"
                required
                maxLength={12}
                value={values.nic}
                onChange={(event) => handleFieldChange("nic", event.target.value)}
                aria-invalid={Boolean(fieldErrors.nic)}
                aria-describedby={
                  fieldErrors.nic ? "register-nic-error register-nic-hint" : "register-nic-hint"
                }
                className={fieldErrors.nic ? "input-invalid" : undefined}
              />
              <p id="register-nic-hint" className="auth-hint">
                9 digits + V/X, or 12 digits.
              </p>
              {fieldErrors.nic && (
                <p id="register-nic-error" className="auth-field-error" role="alert">
                  {fieldErrors.nic}
                </p>
              )}
            </div>

            <div className="auth-field">
              <label htmlFor="register-phone">Phone Number</label>
              <input
                id="register-phone"
                name="phone"
                type="tel"
                autoComplete="tel"
                placeholder="07XXXXXXXX"
                required
                maxLength={10}
                value={values.phone}
                onChange={(event) => handleFieldChange("phone", event.target.value)}
                aria-invalid={Boolean(fieldErrors.phone)}
                aria-describedby={fieldErrors.phone ? "register-phone-error" : undefined}
                className={fieldErrors.phone ? "input-invalid" : undefined}
              />
              {fieldErrors.phone && (
                <p id="register-phone-error" className="auth-field-error" role="alert">
                  {fieldErrors.phone}
                </p>
              )}
            </div>
          </div>

          <div className="auth-row">
            <div className="auth-field">
              <label htmlFor="register-dob">Date of Birth</label>
              <input
                id="register-dob"
                name="dateOfBirth"
                type="date"
                required
                min="1900-01-01"
                max={maxDateOfBirth}
                value={values.dateOfBirth}
                onChange={(event) => handleFieldChange("dateOfBirth", event.target.value)}
                aria-invalid={Boolean(fieldErrors.dateOfBirth)}
                aria-describedby={fieldErrors.dateOfBirth ? "register-dob-error" : undefined}
                className={fieldErrors.dateOfBirth ? "input-invalid" : undefined}
              />
              {fieldErrors.dateOfBirth && (
                <p id="register-dob-error" className="auth-field-error" role="alert">
                  {fieldErrors.dateOfBirth}
                </p>
              )}
            </div>

            <div className="auth-field">
              <label htmlFor="register-gender">Gender</label>
              <select
                id="register-gender"
                name="gender"
                required
                value={values.gender}
                onChange={(event) => handleFieldChange("gender", event.target.value)}
                aria-invalid={Boolean(fieldErrors.gender)}
                aria-describedby={fieldErrors.gender ? "register-gender-error" : undefined}
                className={fieldErrors.gender ? "input-invalid" : undefined}
              >
                <option value="">Select gender</option>
                <option value="MALE">Male</option>
                <option value="FEMALE">Female</option>
                <option value="OTHER">Other</option>
              </select>
              {fieldErrors.gender && (
                <p id="register-gender-error" className="auth-field-error" role="alert">
                  {fieldErrors.gender}
                </p>
              )}
            </div>
          </div>

          <div className="auth-field">
            <label htmlFor="register-email">Email Address</label>
            <input
              id="register-email"
              name="email"
              type="email"
              autoComplete="email"
              required
              maxLength={254}
              value={values.email}
              onChange={(event) => handleFieldChange("email", event.target.value)}
              aria-invalid={Boolean(fieldErrors.email)}
              aria-describedby={fieldErrors.email ? "register-email-error" : undefined}
              className={fieldErrors.email ? "input-invalid" : undefined}
            />
            {fieldErrors.email && (
              <p id="register-email-error" className="auth-field-error" role="alert">
                {fieldErrors.email}
              </p>
            )}
          </div>

          <div className="auth-field">
            <label htmlFor="register-address">Address</label>
            <textarea
              id="register-address"
              name="address"
              autoComplete="street-address"
              rows={2}
              required
              maxLength={500}
              value={values.address}
              onChange={(event) => handleFieldChange("address", event.target.value)}
              aria-invalid={Boolean(fieldErrors.address)}
              aria-describedby={fieldErrors.address ? "register-address-error" : undefined}
              className={fieldErrors.address ? "input-invalid" : undefined}
            />
            {fieldErrors.address && (
              <p id="register-address-error" className="auth-field-error" role="alert">
                {fieldErrors.address}
              </p>
            )}
          </div>

          <div className="auth-field">
            <label htmlFor="register-password">Password</label>
            <input
              id="register-password"
              name="password"
              type="password"
              autoComplete="new-password"
              required
              value={values.password}
              onChange={(event) => handleFieldChange("password", event.target.value)}
              aria-invalid={Boolean(fieldErrors.password)}
              aria-describedby={
                fieldErrors.password
                  ? "register-password-error password-requirements"
                  : "password-requirements"
              }
              className={fieldErrors.password ? "input-invalid" : undefined}
            />
            <p id="password-requirements" className="auth-hint">
              At least 8 characters, including a letter, a number, and a symbol.
            </p>
            {fieldErrors.password && (
              <p id="register-password-error" className="auth-field-error" role="alert">
                {fieldErrors.password}
              </p>
            )}
          </div>

          {error && <p className="auth-error" role="alert">{error}</p>}

          <button
            type="submit"
            className="primary-button"
            disabled={submitting}
          >
            {submitting ? "Creating Account..." : "Create Account"}
          </button>
        </form>
      )}

      <p className="auth-switch">
        Already have an account?{" "}
        <Link href="/login">Sign In</Link>
      </p>
    </>
  );
}
