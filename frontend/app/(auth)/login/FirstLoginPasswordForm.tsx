"use client";

import { useState } from "react";
import type { FormEvent } from "react";
import { submitAuthRequest } from "@/lib/auth-client";

/*
 * AD-03 (proposed — pending TL-01 approval): shown when login reports that an ADMIN-issued
 * temporary password must be replaced. No session exists yet; after success the user signs in
 * again with the new password. Passwords are cleared from state after every attempt.
 */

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
      <h2>Set a New Password</h2>
      <p className="auth-description">
        You signed in with a temporary password. Choose a new password to continue.
      </p>

      <form className="auth-form" onSubmit={handleSubmit}>
        <label htmlFor="first-login-new-password">New Password</label>
        <input
          id="first-login-new-password"
          name="newPassword"
          type="password"
          autoComplete="new-password"
          required
          maxLength={128}
          aria-describedby="first-login-password-rule"
          value={newPassword}
          onChange={(event) => setNewPassword(event.target.value)}
        />
        <small id="first-login-password-rule">
          At least 8 characters with a letter, a digit and a symbol.
        </small>

        <label htmlFor="first-login-confirm-password">Confirm New Password</label>
        <input
          id="first-login-confirm-password"
          name="confirmPassword"
          type="password"
          autoComplete="new-password"
          required
          maxLength={128}
          value={confirmPassword}
          onChange={(event) => setConfirmPassword(event.target.value)}
        />

        {error && <p className="auth-error" role="alert">{error}</p>}

        <button type="submit" className="primary-button" disabled={submitting}>
          {submitting ? "Saving..." : "Set Password"}
        </button>
        <button type="button" className="secondary-button" onClick={onCancel} disabled={submitting}>
          Back to Sign In
        </button>
      </form>
    </>
  );
}
