"use client";

import { useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError, apiPut } from "@/lib/api";
import {
  sanitizeProfileFieldErrors,
  validateProfileFields,
} from "@/lib/profile-validation";
import type {
  CustomerProfile,
  ProfileFieldErrors,
  ProfileFieldName,
} from "@/lib/profile-validation";
import { getTodayInColombo } from "@/lib/registration-validation";

interface ProfileFormProps {
  initialProfile: CustomerProfile;
  onSaved: (updatedProfile: CustomerProfile) => void;
}

export default function ProfileForm({
  initialProfile,
  onSaved,
}: ProfileFormProps) {
  const [values, setValues] = useState<CustomerProfile>(initialProfile);
  const [fieldErrors, setFieldErrors] = useState<ProfileFieldErrors>({});
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [saving, setSaving] = useState(false);

  const maxDateOfBirth = getTodayInColombo();
  const hasChanges =
    values.fullName !== initialProfile.fullName
    || values.nic !== initialProfile.nic
    || values.dateOfBirth !== initialProfile.dateOfBirth
    || values.gender !== initialProfile.gender
    || values.phone !== initialProfile.phone
    || values.email !== initialProfile.email
    || values.address !== initialProfile.address;

  function handleFieldChange(field: ProfileFieldName, nextValue: string) {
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
    if (success) {
      setSuccess("");
    }
  }

  function handleReset() {
    setValues(initialProfile);
    setFieldErrors({});
    setError("");
    setSuccess("");
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSuccess("");

    const clientErrors = validateProfileFields(values, maxDateOfBirth);
    if (Object.keys(clientErrors).length > 0) {
      setFieldErrors(clientErrors);
      setError("Please correct the highlighted fields and try again.");
      return;
    }

    setFieldErrors({});
    setSaving(true);
    try {
      const updated = await apiPut<CustomerProfile>("/customers/me/profile", {
        fullName: values.fullName.trim(),
        nic: values.nic.trim().toUpperCase(),
        dateOfBirth: values.dateOfBirth.trim(),
        gender: values.gender.trim().toUpperCase(),
        phone: values.phone.trim(),
        email: values.email.trim(),
        address: values.address.trim(),
      });
      setValues(updated);
      onSaved(updated);
      setSuccess("Your profile has been updated.");
    } catch (requestError) {
      if (requestError instanceof ApiRequestError) {
        const serverFieldErrors = sanitizeProfileFieldErrors(requestError.fieldErrors);
        if (serverFieldErrors) {
          setFieldErrors(serverFieldErrors);
        }
        setError(requestError.message);
      } else {
        setError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to update your profile. Please try again.",
        );
      }
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="auth-form profile-form" onSubmit={handleSubmit} noValidate>
      <div className="auth-field">
        <label htmlFor="profile-full-name">Full Name</label>
        <input
          id="profile-full-name"
          name="fullName"
          type="text"
          autoComplete="name"
          required
          maxLength={150}
          value={values.fullName}
          onChange={(event) => handleFieldChange("fullName", event.target.value)}
          aria-invalid={Boolean(fieldErrors.fullName)}
          aria-describedby={fieldErrors.fullName ? "profile-full-name-error" : undefined}
          className={fieldErrors.fullName ? "input-invalid" : undefined}
        />
        {fieldErrors.fullName && (
          <p id="profile-full-name-error" className="auth-field-error" role="alert">
            {fieldErrors.fullName}
          </p>
        )}
      </div>

      <div className="auth-row">
        <div className="auth-field">
          <label htmlFor="profile-nic">NIC</label>
          <input
            id="profile-nic"
            name="nic"
            type="text"
            placeholder="912345678V or 199123456789"
            required
            maxLength={12}
            value={values.nic}
            onChange={(event) => handleFieldChange("nic", event.target.value)}
            aria-invalid={Boolean(fieldErrors.nic)}
            aria-describedby={
              fieldErrors.nic ? "profile-nic-error profile-nic-hint" : "profile-nic-hint"
            }
            className={fieldErrors.nic ? "input-invalid" : undefined}
          />
          <p id="profile-nic-hint" className="auth-hint">
            9 digits + V/X, or 12 digits.
          </p>
          {fieldErrors.nic && (
            <p id="profile-nic-error" className="auth-field-error" role="alert">
              {fieldErrors.nic}
            </p>
          )}
        </div>

        <div className="auth-field">
          <label htmlFor="profile-phone">Phone Number</label>
          <input
            id="profile-phone"
            name="phone"
            type="tel"
            autoComplete="tel"
            placeholder="07XXXXXXXX"
            required
            maxLength={10}
            value={values.phone}
            onChange={(event) => handleFieldChange("phone", event.target.value)}
            aria-invalid={Boolean(fieldErrors.phone)}
            aria-describedby={fieldErrors.phone ? "profile-phone-error" : undefined}
            className={fieldErrors.phone ? "input-invalid" : undefined}
          />
          {fieldErrors.phone && (
            <p id="profile-phone-error" className="auth-field-error" role="alert">
              {fieldErrors.phone}
            </p>
          )}
        </div>
      </div>

      <div className="auth-row">
        <div className="auth-field">
          <label htmlFor="profile-dob">Date of Birth</label>
          <input
            id="profile-dob"
            name="dateOfBirth"
            type="date"
            required
            min="1900-01-01"
            max={maxDateOfBirth}
            value={values.dateOfBirth}
            onChange={(event) => handleFieldChange("dateOfBirth", event.target.value)}
            aria-invalid={Boolean(fieldErrors.dateOfBirth)}
            aria-describedby={fieldErrors.dateOfBirth ? "profile-dob-error" : undefined}
            className={fieldErrors.dateOfBirth ? "input-invalid" : undefined}
          />
          {fieldErrors.dateOfBirth && (
            <p id="profile-dob-error" className="auth-field-error" role="alert">
              {fieldErrors.dateOfBirth}
            </p>
          )}
        </div>

        <div className="auth-field">
          <label htmlFor="profile-gender">Gender</label>
          <select
            id="profile-gender"
            name="gender"
            required
            value={values.gender}
            onChange={(event) => handleFieldChange("gender", event.target.value)}
            aria-invalid={Boolean(fieldErrors.gender)}
            aria-describedby={fieldErrors.gender ? "profile-gender-error" : undefined}
            className={fieldErrors.gender ? "input-invalid" : undefined}
          >
            <option value="">Select gender</option>
            <option value="MALE">Male</option>
            <option value="FEMALE">Female</option>
            <option value="OTHER">Other</option>
          </select>
          {fieldErrors.gender && (
            <p id="profile-gender-error" className="auth-field-error" role="alert">
              {fieldErrors.gender}
            </p>
          )}
        </div>
      </div>

      <div className="auth-field">
        <label htmlFor="profile-email">Email Address</label>
        <input
          id="profile-email"
          name="email"
          type="email"
          autoComplete="email"
          required
          maxLength={254}
          value={values.email}
          onChange={(event) => handleFieldChange("email", event.target.value)}
          aria-invalid={Boolean(fieldErrors.email)}
          aria-describedby={fieldErrors.email ? "profile-email-error" : undefined}
          className={fieldErrors.email ? "input-invalid" : undefined}
        />
        {fieldErrors.email && (
          <p id="profile-email-error" className="auth-field-error" role="alert">
            {fieldErrors.email}
          </p>
        )}
      </div>

      <div className="auth-field">
        <label htmlFor="profile-address">Address</label>
        <textarea
          id="profile-address"
          name="address"
          autoComplete="street-address"
          rows={3}
          required
          maxLength={500}
          value={values.address}
          onChange={(event) => handleFieldChange("address", event.target.value)}
          aria-invalid={Boolean(fieldErrors.address)}
          aria-describedby={fieldErrors.address ? "profile-address-error" : undefined}
          className={fieldErrors.address ? "input-invalid" : undefined}
        />
        {fieldErrors.address && (
          <p id="profile-address-error" className="auth-field-error" role="alert">
            {fieldErrors.address}
          </p>
        )}
      </div>

      {error && (
        <p className="auth-error" role="alert">
          {error}
        </p>
      )}
      {success && (
        <p className="auth-success" role="status">
          {success}
        </p>
      )}

      <div className="profile-actions">
        <button
          type="submit"
          className="primary-button"
          disabled={saving || !hasChanges}
        >
          {saving ? "Saving Changes..." : "Save Changes"}
        </button>
        <button
          type="button"
          className="secondary-button"
          disabled={saving || !hasChanges}
          onClick={handleReset}
        >
          Reset
        </button>
      </div>
    </form>
  );
}
