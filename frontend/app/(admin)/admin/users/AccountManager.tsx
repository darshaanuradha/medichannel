"use client";

import { useCallback, useEffect, useState } from "react";
import type { FormEvent } from "react";
import { apiGet, apiPost } from "@/lib/api";

/*
 * AD-05 (proposed — pending TL-01 approval of the account API):
 * ADMIN account provisioning (AD-01) and lifecycle management (AD-02).
 * Shows only account id, role and status — no email, credentials or clinical data.
 */

export type AccountRole = "ADMIN" | "CUSTOMER" | "DOCTOR" | "MANAGER";

export interface AdminAccount {
  userId: string;
  role: AccountRole;
  active: boolean;
}

export interface AdminAccountPage {
  items: AdminAccount[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

const PAGE_SIZE = 20;
const ROLE_FILTERS: Array<AccountRole | ""> = ["", "ADMIN", "MANAGER", "DOCTOR", "CUSTOMER"];
const PROVISIONABLE_ROLES: AccountRole[] = ["DOCTOR", "MANAGER"];

export function accountListEndpoint(
  page: number,
  role: string,
  active: string,
  search = "",
): string {
  const params = new URLSearchParams({ page: String(page), size: String(PAGE_SIZE) });
  if (role) params.set("role", role);
  if (active) params.set("active", active);
  if (search.trim()) params.set("search", search.trim());
  return `/admin/accounts?${params.toString()}`;
}

export interface PasswordResetResult {
  userId: string;
  role: AccountRole;
  temporaryPassword: string;
  expiresAt: string;
}

const RESETTABLE_ROLES: AccountRole[] = ["DOCTOR", "MANAGER"];

function formatExpiry(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "within 24 hours" : `on ${date.toLocaleString()}`;
}

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback;
}

export default function AccountManager() {
  const [accounts, setAccounts] = useState<AdminAccountPage | null>(null);
  const [page, setPage] = useState(0);
  const [roleFilter, setRoleFilter] = useState("");
  const [activeFilter, setActiveFilter] = useState("");
  const [searchDraft, setSearchDraft] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState("");
  const [busyAccountId, setBusyAccountId] = useState<string | null>(null);

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [newRole, setNewRole] = useState<AccountRole>("DOCTOR");
  const [creating, setCreating] = useState(false);
  const [formError, setFormError] = useState("");
  const [message, setMessage] = useState("");
  // Held only in memory until the ADMIN dismisses it; never persisted.
  const [issuedPassword, setIssuedPassword] = useState<PasswordResetResult | null>(null);

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setListError("");
    try {
      setAccounts(await apiGet<AdminAccountPage>(
        accountListEndpoint(page, roleFilter, activeFilter, appliedSearch),
      ));
    } catch (error) {
      setAccounts(null);
      setListError(errorMessage(error, "Accounts could not be loaded."));
    } finally {
      setLoading(false);
    }
  }, [page, roleFilter, activeFilter, appliedSearch]);

  useEffect(() => {
    let active = true;
    async function fetchAccounts() {
      try {
        const data = await apiGet<AdminAccountPage>(
          accountListEndpoint(page, roleFilter, activeFilter, appliedSearch),
        );
        if (!active) return;
        setListError("");
        setAccounts(data);
      } catch (error) {
        if (!active) return;
        setAccounts(null);
        setListError(errorMessage(error, "Accounts could not be loaded."));
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void fetchAccounts();
    return () => {
      active = false;
    };
  }, [page, roleFilter, activeFilter, appliedSearch]);

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError("");
    setMessage("");

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) {
      setFormError("Email and initial password are required.");
      return;
    }

    setCreating(true);
    try {
      const created = await apiPost<AdminAccount>("/admin/accounts", {
        email: trimmedEmail,
        password,
        role: newRole,
      });
      setEmail("");
      setPassword("");
      setMessage(`${created.role} account #${created.userId} was created.`);
      await loadAccounts();
    } catch (error) {
      setPassword("");
      setFormError(errorMessage(error, "The account could not be created."));
    } finally {
      setCreating(false);
    }
  }

  async function handleStatusChange(account: AdminAccount) {
    const action = account.active ? "deactivate" : "activate";
    if (account.active
        && !window.confirm(`Deactivate ${account.role} account #${account.userId}? `
          + "The user will not be able to sign in.")) {
      return;
    }

    setBusyAccountId(account.userId);
    setListError("");
    setMessage("");
    try {
      const updated = await apiPost<AdminAccount>(
        `/admin/accounts/${encodeURIComponent(account.userId)}/${action}`,
        {},
      );
      setMessage(`Account #${updated.userId} is now ${updated.active ? "active" : "inactive"}.`);
      await loadAccounts();
    } catch (error) {
      setListError(errorMessage(error, "The account status could not be changed."));
    } finally {
      setBusyAccountId(null);
    }
  }

  // AD-03 (proposed — pending TL-01 approval): server-generated one-time temporary password.
  async function handleResetPassword(account: AdminAccount) {
    if (!window.confirm(`Reset the password for ${account.role} account #${account.userId}? `
        + "Their current password stops working and they must set a new one at next sign-in.")) {
      return;
    }

    setBusyAccountId(account.userId);
    setListError("");
    setMessage("");
    setIssuedPassword(null);
    try {
      const reset = await apiPost<PasswordResetResult>(
        `/admin/accounts/${encodeURIComponent(account.userId)}/reset-password`,
        {},
      );
      setIssuedPassword(reset);
    } catch (error) {
      setListError(errorMessage(error, "The password could not be reset."));
    } finally {
      setBusyAccountId(null);
    }
  }

  async function handleUnlockAccount(account: AdminAccount) {
    setBusyAccountId(account.userId);
    setListError("");
    setMessage("");
    try {
      const unlocked = await apiPost<AdminAccount>(
        `/admin/accounts/${encodeURIComponent(account.userId)}/unlock`,
        {},
      );
      setMessage(`Account #${unlocked.userId} login lockout was cleared.`);
      await loadAccounts();
    } catch (error) {
      setListError(errorMessage(error, "The account could not be unlocked."));
    } finally {
      setBusyAccountId(null);
    }
  }

  function changeFilter(update: () => void) {
    setLoading(true);
    setListError("");
    update();
    setPage(0);
  }

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    changeFilter(() => setAppliedSearch(searchDraft.trim()));
  }

  const totalPages = accounts?.totalPages ?? 0;

  return (
    <>
      <section className="content-panel" aria-labelledby="create-account-heading">
        <h3 id="create-account-heading">Create staff account</h3>
        <p className="staff-create-hint">
          Creates a DOCTOR or MANAGER login with a 24-hour temporary initial password that must
          be changed on first sign-in. Share it through a secure channel; it is never shown again.
        </p>

        <form className="staff-create-form account-create-form" onSubmit={(event) => void handleCreate(event)} noValidate>
          <label className="staff-create-field">
            <span>Email</span>
            <input
              type="email"
              autoComplete="off"
              aria-invalid={formError ? true : undefined}
              aria-describedby={formError ? "create-account-error" : undefined}
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              maxLength={254}
              required
            />
          </label>

          <label className="staff-create-field">
            <span>Initial password</span>
            <input
              type="password"
              autoComplete="new-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              maxLength={128}
              aria-describedby={formError ? "password-rule create-account-error" : "password-rule"}
              aria-invalid={formError ? true : undefined}
              required
            />
            <small id="password-rule">At least 8 characters with a letter, a digit and a symbol.</small>
          </label>

          <label className="staff-create-field">
            <span>Role</span>
            <select
              value={newRole}
              onChange={(event) => setNewRole(event.target.value as AccountRole)}
            >
              {PROVISIONABLE_ROLES.map((role) => (
                <option key={role} value={role}>{role}</option>
              ))}
            </select>
          </label>

          <div className="account-form-actions">
            <button type="submit" className="primary-button" disabled={creating}>
              {creating ? "Creating..." : "Create account"}
            </button>
          </div>
        </form>

        {formError && <p id="create-account-error" className="staff-create-alert staff-create-alert-error" role="alert">{formError}</p>}
      </section>

      {message && <p className="staff-create-alert staff-create-alert-success" role="status">{message}</p>}

      {issuedPassword && (
        <section className="staff-code-panel" aria-labelledby="issued-password-heading" role="status">
          <h3 id="issued-password-heading">
            Temporary password for {issuedPassword.role} account #{issuedPassword.userId}
          </h3>
          <p>
            Give this to the staff member through a secure channel. It is shown only once, expires
            {" "}{formatExpiry(issuedPassword.expiresAt)}, and must be changed at first sign-in.
          </p>
          <code className="staff-code-value">{issuedPassword.temporaryPassword}</code>
          <div className="staff-code-actions">
            <button
              type="button"
              className="secondary-button"
              onClick={() => void navigator.clipboard?.writeText(issuedPassword.temporaryPassword)}
            >
              Copy
            </button>
            <button type="button" className="primary-button" onClick={() => setIssuedPassword(null)}>
              Done, hide it
            </button>
          </div>
        </section>
      )}

      <section className="content-panel" aria-labelledby="accounts-heading" aria-busy={loading}>
        <div className="staff-list-header">
          <h3 id="accounts-heading">
            Accounts{accounts ? ` (${accounts.totalElements})` : ""}
          </h3>

          <form className="account-filters" onSubmit={handleSearchSubmit}>
            <label className="staff-create-field">
              <span>Search (ID, email, or role)</span>
              <input
                type="search"
                value={searchDraft}
                onChange={(event) => setSearchDraft(event.target.value)}
                placeholder="e.g. #10 or doctor@clinic.lk"
                maxLength={120}
              />
            </label>

            <label className="staff-create-field">
              <span>Role</span>
              <select
                value={roleFilter}
                onChange={(event) => changeFilter(() => setRoleFilter(event.target.value))}
              >
                {ROLE_FILTERS.map((role) => (
                  <option key={role || "all"} value={role}>{role || "All roles"}</option>
                ))}
              </select>
            </label>

            <label className="staff-create-field">
              <span>Status</span>
              <select
                value={activeFilter}
                onChange={(event) => changeFilter(() => setActiveFilter(event.target.value))}
              >
                <option value="">All</option>
                <option value="true">Active</option>
                <option value="false">Inactive</option>
              </select>
            </label>

            <button type="submit" className="primary-button" disabled={loading}>
              Search
            </button>

            {appliedSearch && (
              <button
                type="button"
                className="secondary-button"
                onClick={() => {
                  setSearchDraft("");
                  changeFilter(() => setAppliedSearch(""));
                }}
                disabled={loading}
              >
                Clear
              </button>
            )}

            <button
              type="button"
              className="secondary-button"
              onClick={() => void loadAccounts()}
              disabled={loading}
            >
              Refresh
            </button>
          </form>
        </div>

        {listError && <p className="staff-create-alert staff-create-alert-error" role="alert">{listError}</p>}

        {loading ? (
          <p className="staff-list-state" role="status">Loading accounts...</p>
        ) : !accounts || accounts.items.length === 0 ? (
          <p className="staff-list-state">{listError ? "" : "No accounts match these filters."}</p>
        ) : (
          <div className="staff-table-scroll">
            <table className="staff-table">
              <caption className="staff-table-caption">
                Accounts, page {page + 1}{totalPages > 1 ? ` of ${totalPages}` : ""}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Account</th>
                  <th scope="col">Role</th>
                  <th scope="col">Status</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {accounts.items.map((account) => (
                  <tr key={account.userId}>
                    <td>#{account.userId}</td>
                    <td>{account.role}</td>
                    <td>
                      <span className={account.active ? "account-status-active" : "account-status-inactive"}>
                        {account.active ? "Active" : "Inactive"}
                      </span>
                    </td>
                    <td>
                      <button
                        type="button"
                        className={account.active ? "secondary-button account-action-danger" : "secondary-button"}
                        onClick={() => void handleStatusChange(account)}
                        disabled={busyAccountId !== null}
                        aria-label={`${account.active ? "Deactivate" : "Activate"} account #${account.userId}`}
                      >
                        {busyAccountId === account.userId
                          ? "Saving..."
                          : account.active ? "Deactivate" : "Activate"}
                      </button>
                      {RESETTABLE_ROLES.includes(account.role) && (
                        <button
                          type="button"
                          className="secondary-button"
                          onClick={() => void handleResetPassword(account)}
                          disabled={busyAccountId !== null}
                          aria-label={`Reset password for account #${account.userId}`}
                        >
                          Reset password
                        </button>
                      )}
                      <button
                        type="button"
                        className="secondary-button"
                        onClick={() => void handleUnlockAccount(account)}
                        disabled={busyAccountId !== null}
                        aria-label={`Unlock account #${account.userId}`}
                      >
                        Unlock
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {totalPages > 1 && (
          <nav className="staff-pagination" aria-label="Account pages">
            <button
              type="button"
              className="secondary-button"
              onClick={() => setPage((current) => Math.max(0, current - 1))}
              disabled={loading || page === 0}
            >
              Previous
            </button>
            <span aria-live="polite">Page {page + 1} of {totalPages}</span>
            <button
              type="button"
              className="secondary-button"
              onClick={() => setPage((current) => current + 1)}
              disabled={loading || page + 1 >= totalPages}
            >
              Next
            </button>
          </nav>
        )}
      </section>
    </>
  );
}
