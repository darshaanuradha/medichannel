-- AD-04 (proposed — pending TL-03 migration review): make audit_logs append-only.
--
-- Rules:
--   * INSERT is unrestricted (application writers only insert).
--   * UPDATE is refused, except the existing V2 rule `ON DELETE SET NULL` on user_id:
--     when a user row is deleted, PostgreSQL nulls the actor id and nothing else changes.
--   * DELETE is refused unless the current transaction set
--     `medichannel.audit_purge = 'on'` with set_config(..., true). That flag is reserved
--     for the retention purge whose period TL-01 has not set yet, and for disposable
--     test-database cleanup.
--   * TRUNCATE is always refused.
-- V1–V10 are not changed.

CREATE OR REPLACE FUNCTION audit_logs_reject_change()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.user_id IS NOT NULL
                AND NEW.user_id IS NULL
                AND NEW.id = OLD.id
                AND NEW.action = OLD.action
                AND NEW.entity_type IS NOT DISTINCT FROM OLD.entity_type
                AND NEW.entity_id IS NOT DISTINCT FROM OLD.entity_id
                AND NEW.ip_address IS NOT DISTINCT FROM OLD.ip_address
                AND NEW.created_at = OLD.created_at THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'audit_logs is append-only' USING ERRCODE = 'insufficient_privilege';
    END IF;

    IF TG_OP = 'DELETE' THEN
        IF current_setting('medichannel.audit_purge', true) = 'on' THEN
            RETURN OLD;
        END IF;
        RAISE EXCEPTION 'audit_logs is append-only' USING ERRCODE = 'insufficient_privilege';
    END IF;

    -- TRUNCATE
    RAISE EXCEPTION 'audit_logs is append-only' USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER audit_logs_append_only_rows
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_reject_change();

CREATE TRIGGER audit_logs_append_only_truncate
    BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION audit_logs_reject_change();

-- Newest-first listing and the 24-hour overview counts filter on time and action.
CREATE INDEX idx_audit_logs_created
    ON audit_logs (created_at DESC);

CREATE INDEX idx_audit_logs_action_created
    ON audit_logs (action, created_at DESC);
