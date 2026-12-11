"use client";

import { useState } from "react";
import type { FormEvent } from "react";
import PasswordField from "@/components/auth/PasswordField";
import { submitAuthRequest } from "@/lib/auth-client";

interface Props {
  email: string;
  temporaryPassword: string;
  onDone: (message: string) => void;
  onCancel: () => void;
}

export default function FirstLoginPasswordForm({ email, temporaryPassword, onDone, onCancel }: Props) {
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");

    if (newPassword !== confirmPassword) {
      setError("The new passwords do not match.");
      return;
    }
    if (newPassword === temporaryPassword) {
      setError("Choose a password that is different from the temporary one.");
      return;
    }

    setSubmitting(true);
    try {
      await submitAuthRequest("first-login-password", { email, temporaryPassword, newPassword });
      onDone("Your password was changed. Sign in with your new password.");
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Your password could not be changed. Please try again.",
      );
    } finally {
      setNewPassword("");
      setConfirmPassword("");
      setSubmitting(false);
    }
  }

  return (
    <>
      <span className="auth-card-eyebrow">First-Time Sign In</span>
      <h2>Set a New Password</h2>
      <p className="auth-description">
        Replace your administrator-issued temporary password to activate your access.
      </p>

      <form className="auth-form" onSubmit={handleSubmit}>
        <PasswordField
          id="first-login-new-password"
          name="newPassword"
          label="New Password"
          autoComplete="new-password"
          placeholder="Create a strong password"
          value={newPassword}
          onChange={setNewPassword}
          showPolicyChecklist
        />

        <PasswordField
          id="first-login-confirm-password"
          name="confirmPassword"
          label="Confirm New Password"
          autoComplete="new-password"
          placeholder="Re-enter your new password"
          value={confirmPassword}
          onChange={setConfirmPassword}
        />

        {error && <p className="auth-error" role="alert">{error}</p>}

        <div className="auth-form-actions auth-form-actions-row">
          <button type="button" className="secondary-button" onClick={onCancel} disabled={submitting}>
            Back to Sign In
          </button>
          <button type="submit" className="primary-button" disabled={submitting}>
            {submitting ? "Saving..." : "Set Password"}
          </button>
        </div>
      </form>
    </>
  );
}
