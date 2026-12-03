-- AD-03 (proposed — pending TL-01/TL-03 review): staff password reset and first-login state.
-- must_change_password: the current password is an ADMIN-issued temporary password that must be
-- replaced before a session is issued. temporary_password_expires_at: when that temporary
-- password stops being accepted. Forward-only; V1–V5 are unchanged.
ALTER TABLE public.users
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN temporary_password_expires_at TIMESTAMPTZ NULL;
