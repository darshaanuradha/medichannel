"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { apiGet, apiPost } from "@/lib/api";

export type AccountRole = "ADMIN" | "CUSTOMER" | "DOCTOR" | "MANAGER";
export type AccountStatusValue = "ACTIVE" | "DEACTIVATED" | "PENDING_ACTIVATION";

export interface AdminAccount {
  userId: string;
  role: AccountRole;
  active: boolean;
  accountStatus?: AccountStatusValue;
  locked?: boolean;
  displayName?: string | null;
  email?: string | null;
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
  accountLabel?: string;
  wasDeactivated?: boolean;
}

type PendingConfirmation =
  | { kind: "deactivate"; account: AdminAccount }
  | { kind: "reset-password"; account: AdminAccount };

const RESETTABLE_ROLES: AccountRole[] = ["DOCTOR", "MANAGER"];

function formatExpiry(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "within 24 hours" : `on ${date.toLocaleString()}`;
}

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback;
}

function accountStatusOf(account: AdminAccount): AccountStatusValue {
  if (account.accountStatus === "PENDING_ACTIVATION" || account.accountStatus === "DEACTIVATED") {
    return account.accountStatus;
  }
  return account.active ? "ACTIVE" : "DEACTIVATED";
}

function accountDescriptor(account: AdminAccount): string {
  const parts = [`#${account.userId}`];
  if (account.displayName) {
    parts.push(account.displayName);
  }
  if (account.email) {
    parts.push(`(${account.email})`);
  }
  return parts.join(" ");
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

  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [newRole, setNewRole] = useState<AccountRole>("DOCTOR");
  const [creating, setCreating] = useState(false);
  const [formError, setFormError] = useState("");
  const [message, setMessage] = useState("");
  const [pendingConfirmation, setPendingConfirmation] = useState<PendingConfirmation | null>(null);
  // Held only in memory until the ADMIN dismisses it; never persisted.
  const [issuedPassword, setIssuedPassword] = useState<PasswordResetResult | null>(null);
  const [copiedPassword, setCopiedPassword] = useState(false);
  const issuedPasswordRef = useRef<HTMLElement | null>(null);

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

  useEffect(() => {
    if (issuedPassword && issuedPasswordRef.current) {
      issuedPasswordRef.current.scrollIntoView?.({ behavior: "smooth", block: "nearest" });
    }
  }, [issuedPassword]);

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError("");
    setMessage("");

    const trimmedEmail = email.trim();
    const trimmedName = displayName.trim();
    if (!trimmedEmail || !password) {
      setFormError("Email and initial password are required.");
      return;
    }

    setCreating(true);
    try {
      const payload: { email: string; password: string; role: AccountRole; displayName?: string } = {
        email: trimmedEmail,
        password,
        role: newRole,
      };
      if (trimmedName) {
        payload.displayName = trimmedName;
      }
      const created = await apiPost<AdminAccount>("/admin/accounts", payload);
      setDisplayName("");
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

  async function executeStatusChange(account: AdminAccount, action: "activate" | "deactivate") {
    setBusyAccountId(account.userId);
    setPendingConfirmation(null);
    setListError("");
    setMessage("");
    try {
      const updated = await apiPost<AdminAccount>(
        `/admin/accounts/${encodeURIComponent(account.userId)}/${action}`,
        {},
      );
      setMessage(`Account #${updated.userId} is now ${updated.active ? "active" : "deactivated"}.`);
      await loadAccounts();
    } catch (error) {
      setListError(errorMessage(error, "The account status could not be changed."));
    } finally {
      setBusyAccountId(null);
    }
  }

  function handleStatusClick(account: AdminAccount) {
    if (account.active) {
      setPendingConfirmation({ kind: "deactivate", account });
      return;
    }
    void executeStatusChange(account, "activate");
  }

  async function executeResetPassword(account: AdminAccount) {
    setBusyAccountId(account.userId);
    setPendingConfirmation(null);
    setListError("");
    setMessage("");
    setIssuedPassword(null);
    setCopiedPassword(false);
    try {
      const reset = await apiPost<PasswordResetResult>(
        `/admin/accounts/${encodeURIComponent(account.userId)}/reset-password`,
        {},
      );
      setIssuedPassword({
        ...reset,
        accountLabel: accountDescriptor(account),
        wasDeactivated: accountStatusOf(account) === "DEACTIVATED",
      });
      await loadAccounts();
    } catch (error) {
      setListError(
        errorMessage(
          error,
          "The password could not be reset. Only activated DOCTOR or MANAGER accounts can be reset.",
        ),
      );
    } finally {
      setBusyAccountId(null);
    }
  }

  async function handleCopyTemporaryPassword(value: string) {
    try {
      await navigator.clipboard?.writeText(value);
      setCopiedPassword(true);
      window.setTimeout(() => setCopiedPassword(false), 2500);
    } catch {
      setCopiedPassword(false);
    }
  }

  async function handleUnlockAccount(account: AdminAccount) {
    setBusyAccountId(account.userId);
    setPendingConfirmation(null);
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
    setPendingConfirmation(null);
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
            <span>Full name (optional)</span>
            <input
              type="text"
              autoComplete="off"
              placeholder="e.g. Dr. Nimal Perera"
              value={displayName}
              onChange={(event) => setDisplayName(event.target.value)}
              maxLength={120}
            />
          </label>

          <label className="staff-create-field">
            <span>Email</span>
            <input
              type="email"
              autoComplete="off"
              placeholder="doctor@clinic.lk"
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
              placeholder="Enter temporary initial password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              maxLength={128}
              aria-describedby={formError ? "password-rule create-account-error" : "password-rule"}
              aria-invalid={formError ? true : undefined}
              required
            />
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

          <div className="account-create-footer">
            <small id="password-rule" className="account-password-rule">
              Password policy: at least 8 characters with a letter, a digit, and a symbol.
            </small>
            <div className="account-form-actions">
              <button type="submit" className="primary-button" disabled={creating}>
                {creating ? "Creating..." : "Create account"}
              </button>
            </div>
          </div>
        </form>

        {formError && <p id="create-account-error" className="staff-create-alert staff-create-alert-error" role="alert">{formError}</p>}
      </section>

      {message && <p className="staff-create-alert staff-create-alert-success" role="status">{message}</p>}

      {issuedPassword && (
        <section
          ref={issuedPasswordRef}
          className="staff-code-panel"
          aria-labelledby="issued-password-heading"
          role="status"
        >
          <h4 id="issued-password-heading">
            Temporary password for {issuedPassword.role} {issuedPassword.accountLabel ?? `#${issuedPassword.userId}`}
          </h4>
          <p>
            Give this to the staff member through a secure channel. It is shown only once, expires
            {" "}{formatExpiry(issuedPassword.expiresAt)}, and must be changed at first sign-in.
          </p>
          {issuedPassword.wasDeactivated && (
            <p>
              <strong>Note:</strong> This account is currently deactivated. Click{" "}
              <strong>Activate</strong> in the table below before the staff member attempts to sign in.
            </p>
          )}
          <code className="staff-code-value">{issuedPassword.temporaryPassword}</code>
          <div className="staff-code-actions">
            <button
              type="button"
              className="secondary-button"
              onClick={() => void handleCopyTemporaryPassword(issuedPassword.temporaryPassword)}
            >
              {copiedPassword ? "Copied!" : "Copy"}
            </button>
            <button
              type="button"
              className="primary-button"
              onClick={() => {
                setIssuedPassword(null);
                setCopiedPassword(false);
              }}
            >
              Done, hide it
            </button>
          </div>
        </section>
      )}

      <section className="content-panel" aria-labelledby="accounts-heading" aria-busy={loading}>
        <div className="staff-list-header">
          <div>
            <h3 id="accounts-heading">
              Accounts{accounts ? ` (${accounts.totalElements})` : ""}
            </h3>
            <p>
              Unlock appears automatically if an account is locked for 15 minutes after 5 failed sign-in attempts.
            </p>
          </div>

          <form className="account-filters" onSubmit={handleSearchSubmit}>
            <label className="staff-create-field">
              <span>Search (ID, name, email, or role)</span>
              <input
                type="search"
                value={searchDraft}
                onChange={(event) => setSearchDraft(event.target.value)}
                placeholder="e.g. #10, Nimal, or doctor@clinic.lk"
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

        {pendingConfirmation && (
          <div className="account-confirm-box" role="region" aria-live="polite">
            {pendingConfirmation.kind === "deactivate" ? (
              <>
                <h4>Confirm deactivation</h4>
                <p>
                  Deactivate {pendingConfirmation.account.role} {accountDescriptor(pendingConfirmation.account)}?
                  The user will immediately be unable to sign in until reactivated.
                </p>
                <div className="staff-code-actions">
                  <button
                    type="button"
                    className="primary-button"
                    disabled={busyAccountId !== null}
                    onClick={() => void executeStatusChange(pendingConfirmation.account, "deactivate")}
                  >
                    Confirm deactivate
                  </button>
                  <button
                    type="button"
                    className="secondary-button"
                    disabled={busyAccountId !== null}
                    onClick={() => setPendingConfirmation(null)}
                  >
                    Cancel
                  </button>
                </div>
              </>
            ) : (
              <>
                <h4>Confirm password reset</h4>
                <p>
                  Reset the password for {pendingConfirmation.account.role} {accountDescriptor(pendingConfirmation.account)}?
                  Their current password will stop working immediately and a 24-hour one-time temporary password will be generated.
                </p>
                <div className="staff-code-actions">
                  <button
                    type="button"
                    className="primary-button"
                    disabled={busyAccountId !== null}
                    onClick={() => void executeResetPassword(pendingConfirmation.account)}
                  >
                    Generate temporary password
                  </button>
                  <button
                    type="button"
                    className="secondary-button"
                    disabled={busyAccountId !== null}
                    onClick={() => setPendingConfirmation(null)}
                  >
                    Cancel
                  </button>
                </div>
              </>
            )}
          </div>
        )}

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
                  <th scope="col">Name</th>
                  <th scope="col">Email</th>
                  <th scope="col">Role</th>
                  <th scope="col">Status</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {accounts.items.map((account) => {
                  const status = accountStatusOf(account);
                  const isPendingActivation = status === "PENDING_ACTIVATION";
                  const isBusy = busyAccountId === account.userId;

                  return (
                    <tr key={account.userId}>
                      <td data-label="Account">#{account.userId}</td>
                      <td data-label="Name">
                        {account.displayName || <span className="account-cell-muted">—</span>}
                      </td>
                      <td data-label="Email" className="account-cell-email">
                        {account.email || <span className="account-cell-muted">—</span>}
                      </td>
                      <td data-label="Role">{account.role}</td>
                      <td data-label="Status">
                        <div className="account-status-group">
                          <span
                            className={
                              isPendingActivation
                                ? "account-status-pending"
                                : account.active
                                  ? "account-status-active"
                                  : "account-status-inactive"
                            }
                          >
                            {isPendingActivation
                              ? "Pending activation"
                              : account.active
                                ? "Active"
                                : "Deactivated"}
                          </span>
                          {account.locked && (
                            <span
                              className="account-status-locked"
                              title="Locked for 15 minutes after 5 failed sign-in attempts"
                            >
                              Locked
                            </span>
                          )}
                        </div>
                      </td>
                      <td data-label="Actions">
                        <div className="account-row-actions">
                          {isPendingActivation ? (
                            <span className="account-cell-muted">
                              Complete onboarding in Staff Onboarding tab
                            </span>
                          ) : (
                            <>
                              <button
                                type="button"
                                className={account.active ? "secondary-button account-action-danger" : "secondary-button"}
                                onClick={() => handleStatusClick(account)}
                                disabled={busyAccountId !== null}
                                aria-label={`${account.active ? "Deactivate" : "Activate"} account #${account.userId}`}
                              >
                                {isBusy
                                  ? "Saving..."
                                  : account.active ? "Deactivate" : "Activate"}
                              </button>
                              {RESETTABLE_ROLES.includes(account.role) && (
                                <button
                                  type="button"
                                  className="secondary-button"
                                  onClick={() => setPendingConfirmation({ kind: "reset-password", account })}
                                  disabled={busyAccountId !== null}
                                  aria-label={`Reset password for account #${account.userId}`}
                                >
                                  Reset password
                                </button>
                              )}
                            </>
                          )}
                          {account.locked && (
                            <button
                              type="button"
                              className="secondary-button"
                              onClick={() => void handleUnlockAccount(account)}
                              disabled={busyAccountId !== null}
                              title="Clear 15-minute lockout caused by 5 failed sign-in attempts"
                              aria-label={`Unlock account #${account.userId}`}
                            >
                              Unlock
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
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
