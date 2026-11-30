CREATE FUNCTION pg_temp.assert_user_state(
    expected_email_hmac VARCHAR,
    expected_status VARCHAR,
    expected_active BOOLEAN
)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    actual_status VARCHAR(24);
    actual_active BOOLEAN;
BEGIN
    SELECT account_status, active
    INTO actual_status, actual_active
    FROM public.users
    WHERE email_hmac = expected_email_hmac;

    IF NOT FOUND
            OR actual_status IS DISTINCT FROM expected_status
            OR actual_active IS DISTINCT FROM expected_active THEN
        RAISE EXCEPTION 'Unexpected state for synthetic user %', expected_email_hmac;
    END IF;
END;
$$;

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state(
        'synthetic-active-email-hmac',
        'ACTIVE',
        TRUE
    );
    PERFORM pg_temp.assert_user_state(
        'synthetic-inactive-email-hmac',
        'DEACTIVATED',
        FALSE
    );

    IF NOT EXISTS (
        SELECT 1
        FROM public.users
        WHERE email_hmac = 'synthetic-inactive-email-hmac'
          AND email_ciphertext = 'synthetic-inactive-email-ciphertext'
          AND password_hash = 'synthetic-inactive-password-hash'
          AND role = 'MANAGER'
          AND locked
          AND failed_login_attempts = 4
    ) THEN
        RAISE EXCEPTION 'Existing user data was not preserved during backfill';
    END IF;
END;
$$;

INSERT INTO public.users (
    email_ciphertext,
    email_hmac,
    password_hash,
    role,
    active,
    locked,
    failed_login_attempts
)
VALUES (
    'synthetic-old-true-ciphertext',
    'synthetic-old-true-hmac',
    'synthetic-old-true-password-hash',
    'CUSTOMER',
    TRUE,
    FALSE,
    0
);

INSERT INTO public.users (
    email_ciphertext,
    email_hmac,
    password_hash,
    role,
    active,
    locked,
    failed_login_attempts
)
VALUES (
    'synthetic-old-false-ciphertext',
    'synthetic-old-false-hmac',
    'synthetic-old-false-password-hash',
    'CUSTOMER',
    FALSE,
    FALSE,
    0
);

INSERT INTO public.users (
    email_ciphertext,
    email_hmac,
    password_hash,
    role,
    locked,
    failed_login_attempts
)
VALUES (
    'synthetic-old-omitted-ciphertext',
    'synthetic-old-omitted-hmac',
    'synthetic-old-omitted-password-hash',
    'CUSTOMER',
    FALSE,
    0
);

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state('synthetic-old-true-hmac', 'ACTIVE', TRUE);
    PERFORM pg_temp.assert_user_state('synthetic-old-false-hmac', 'DEACTIVATED', FALSE);
    PERFORM pg_temp.assert_user_state('synthetic-old-omitted-hmac', 'ACTIVE', TRUE);
END;
$$;

INSERT INTO public.users (
    email_ciphertext,
    email_hmac,
    password_hash,
    role,
    account_status
)
VALUES
    (
        'synthetic-new-active-ciphertext',
        'synthetic-new-active-hmac',
        'synthetic-new-active-password-hash',
        'CUSTOMER',
        'ACTIVE'
    ),
    (
        'synthetic-new-deactivated-ciphertext',
        'synthetic-new-deactivated-hmac',
        'synthetic-new-deactivated-password-hash',
        'CUSTOMER',
        'DEACTIVATED'
    ),
    (
        'synthetic-new-pending-ciphertext',
        'synthetic-new-pending-hmac',
        'synthetic-new-pending-password-hash',
        'DOCTOR',
        'PENDING_ACTIVATION'
    );

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state('synthetic-new-active-hmac', 'ACTIVE', TRUE);
    PERFORM pg_temp.assert_user_state(
        'synthetic-new-deactivated-hmac',
        'DEACTIVATED',
        FALSE
    );
    PERFORM pg_temp.assert_user_state(
        'synthetic-new-pending-hmac',
        'PENDING_ACTIVATION',
        FALSE
    );

    BEGIN
        INSERT INTO public.users (
            email_ciphertext,
            email_hmac,
            password_hash,
            role,
            active,
            account_status
        )
        VALUES (
            'synthetic-inconsistent-insert-ciphertext',
            'synthetic-inconsistent-insert-hmac',
            'synthetic-inconsistent-insert-password-hash',
            'CUSTOMER',
            TRUE,
            'PENDING_ACTIVATION'
        );
        RAISE EXCEPTION 'Expected inconsistent new-style insert to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;
END;
$$;

UPDATE public.users
SET active = TRUE
WHERE email_hmac = 'synthetic-inactive-email-hmac';

UPDATE public.users
SET active = FALSE
WHERE email_hmac = 'synthetic-active-email-hmac';

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state('synthetic-inactive-email-hmac', 'ACTIVE', TRUE);
    PERFORM pg_temp.assert_user_state(
        'synthetic-active-email-hmac',
        'DEACTIVATED',
        FALSE
    );

    BEGIN
        UPDATE public.users
        SET active = TRUE
        WHERE email_hmac = 'synthetic-new-pending-hmac';
        RAISE EXCEPTION 'Expected legacy activation of a pending account to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    PERFORM pg_temp.assert_user_state(
        'synthetic-new-pending-hmac',
        'PENDING_ACTIVATION',
        FALSE
    );
END;
$$;

UPDATE public.users
SET account_status = 'PENDING_ACTIVATION'
WHERE email_hmac = 'synthetic-new-active-hmac';

UPDATE public.users
SET account_status = 'ACTIVE'
WHERE email_hmac = 'synthetic-new-pending-hmac';

UPDATE public.users
SET account_status = 'DEACTIVATED'
WHERE email_hmac = 'synthetic-old-true-hmac';

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state(
        'synthetic-new-active-hmac',
        'PENDING_ACTIVATION',
        FALSE
    );
    PERFORM pg_temp.assert_user_state(
        'synthetic-new-pending-hmac',
        'ACTIVE',
        TRUE
    );
    PERFORM pg_temp.assert_user_state(
        'synthetic-old-true-hmac',
        'DEACTIVATED',
        FALSE
    );

    INSERT INTO public.users (
        email_ciphertext,
        email_hmac,
        password_hash,
        role,
        account_status
    )
    VALUES (
        'synthetic-pending-for-unrelated-update-ciphertext',
        'synthetic-pending-for-unrelated-update-hmac',
        'synthetic-pending-for-unrelated-update-password-hash',
        'MANAGER',
        'PENDING_ACTIVATION'
    );
END;
$$;

UPDATE public.users
SET display_name_ciphertext = 'v1:synthetic-ciphertext-placeholder'
WHERE email_hmac = 'synthetic-pending-for-unrelated-update-hmac';

DO $$
BEGIN
    PERFORM pg_temp.assert_user_state(
        'synthetic-pending-for-unrelated-update-hmac',
        'PENDING_ACTIVATION',
        FALSE
    );

    BEGIN
        UPDATE public.users
        SET account_status = 'INVALID'
        WHERE email_hmac = 'synthetic-new-active-hmac';
        RAISE EXCEPTION 'Expected invalid account status to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        UPDATE public.users
        SET account_status = NULL
        WHERE email_hmac = 'synthetic-new-active-hmac';
        RAISE EXCEPTION 'Expected NULL account status to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        UPDATE public.users
        SET account_status = 'PENDING_ACTIVATION',
            active = TRUE
        WHERE email_hmac = 'synthetic-active-email-hmac';
        RAISE EXCEPTION 'Expected inconsistent simultaneous update to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;
END;
$$;

ALTER TABLE public.users
    DROP CONSTRAINT users_active_account_status_consistency_check;
ALTER TABLE public.users
    DISABLE TRIGGER users_account_status_compatibility_trigger;
UPDATE public.users
SET active = TRUE,
    account_status = 'PENDING_ACTIVATION'
WHERE email_hmac = 'synthetic-pending-for-unrelated-update-hmac';
ALTER TABLE public.users
    ENABLE TRIGGER users_account_status_compatibility_trigger;

DO $$
BEGIN
    BEGIN
        UPDATE public.users
        SET display_name_ciphertext = 'v1:synthetic-ciphertext-placeholder'
        WHERE email_hmac = 'synthetic-pending-for-unrelated-update-hmac';
        RAISE EXCEPTION 'Expected an existing inconsistency to be rejected';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;
END;
$$;

ALTER TABLE public.users
    DISABLE TRIGGER users_account_status_compatibility_trigger;
UPDATE public.users
SET active = FALSE,
    account_status = 'PENDING_ACTIVATION'
WHERE email_hmac = 'synthetic-pending-for-unrelated-update-hmac';
ALTER TABLE public.users
    ENABLE TRIGGER users_account_status_compatibility_trigger;
ALTER TABLE public.users
    ADD CONSTRAINT users_active_account_status_consistency_check
        CHECK (active = (account_status = 'ACTIVE'));

DO $$
DECLARE
    admin_id BIGINT;
    pending_user_id BIGINT;
BEGIN
    SELECT id INTO admin_id
    FROM public.users
    WHERE email_hmac = 'synthetic-admin-email-hmac';

    SELECT id INTO pending_user_id
    FROM public.users
    WHERE email_hmac = 'synthetic-new-pending-hmac';

    IF admin_id IS NULL OR pending_user_id IS NULL THEN
        RAISE EXCEPTION 'Synthetic activation fixtures are missing';
    END IF;

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at
        )
        VALUES (
            9223372036854775000,
            admin_id,
            decode(repeat('a1', 32), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            TIMESTAMPTZ '2026-01-02 00:00:00+00'
        );
        RAISE EXCEPTION 'Expected nonexistent target-user foreign key to fail';
    EXCEPTION
        WHEN foreign_key_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at
        )
        VALUES (
            pending_user_id,
            9223372036854775001,
            decode(repeat('b2', 32), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            TIMESTAMPTZ '2026-01-02 00:00:00+00'
        );
        RAISE EXCEPTION 'Expected nonexistent issuing-user foreign key to fail';
    EXCEPTION
        WHEN foreign_key_violation THEN
            NULL;
    END;

    INSERT INTO public.staff_activation_codes (
        user_id,
        issued_by_user_id,
        code_hmac,
        key_version,
        created_at,
        expires_at
    )
    VALUES (
        pending_user_id,
        admin_id,
        decode(repeat('11', 32), 'hex'),
        1,
        TIMESTAMPTZ '2026-01-01 00:00:00+00',
        TIMESTAMPTZ '2026-01-02 00:00:00+00'
    );

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at
        )
        VALUES (
            pending_user_id,
            admin_id,
            decode(repeat('22', 32), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            TIMESTAMPTZ '2026-01-02 00:00:00+00'
        );
        RAISE EXCEPTION 'Expected duplicate outstanding activation code to fail';
    EXCEPTION
        WHEN unique_violation THEN
            NULL;
    END;

    UPDATE public.staff_activation_codes
    SET consumed_at = TIMESTAMPTZ '2026-01-01 01:00:00+00'
    WHERE user_id = pending_user_id
      AND code_hmac = decode(repeat('11', 32), 'hex');

    INSERT INTO public.staff_activation_codes (
        user_id,
        issued_by_user_id,
        code_hmac,
        key_version,
        created_at,
        expires_at
    )
    VALUES (
        pending_user_id,
        admin_id,
        decode(repeat('22', 32), 'hex'),
        1,
        TIMESTAMPTZ '2026-01-01 00:00:00+00',
        TIMESTAMPTZ '2026-01-02 00:00:00+00'
    );

    UPDATE public.staff_activation_codes
    SET revoked_at = TIMESTAMPTZ '2026-01-01 01:00:00+00'
    WHERE user_id = pending_user_id
      AND code_hmac = decode(repeat('22', 32), 'hex');

    IF (
        SELECT COUNT(*)
        FROM public.staff_activation_codes
        WHERE user_id = pending_user_id
    ) <> 2 THEN
        RAISE EXCEPTION 'Consumed/revoked activation records were not retained';
    END IF;

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at,
            consumed_at,
            revoked_at
        )
        VALUES (
            pending_user_id,
            admin_id,
            decode(repeat('33', 32), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            TIMESTAMPTZ '2026-01-02 00:00:00+00',
            TIMESTAMPTZ '2026-01-01 01:00:00+00',
            TIMESTAMPTZ '2026-01-01 01:00:00+00'
        );
        RAISE EXCEPTION 'Expected consumed-and-revoked code to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;
END;
$$;

DO $$
DECLARE
    admin_id BIGINT;
BEGIN
    SELECT id INTO admin_id
    FROM public.users
    WHERE email_hmac = 'synthetic-admin-email-hmac';

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at
        )
        VALUES (
            admin_id,
            admin_id,
            decode(repeat('44', 31), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            TIMESTAMPTZ '2026-01-02 00:00:00+00'
        );
        RAISE EXCEPTION 'Expected invalid activation HMAC length to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_codes (
            user_id,
            issued_by_user_id,
            code_hmac,
            key_version,
            created_at,
            expires_at
        )
        VALUES (
            admin_id,
            admin_id,
            decode(repeat('55', 32), 'hex'),
            1,
            TIMESTAMPTZ '2026-01-02 00:00:00+00',
            TIMESTAMPTZ '2026-01-01 00:00:00+00'
        );
        RAISE EXCEPTION 'Expected invalid activation timestamps to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    IF to_regclass('public.staff_activation_codes_one_outstanding_per_user') IS NULL
            OR to_regclass('public.staff_activation_codes_user_created') IS NULL
            OR to_regclass('public.staff_activation_codes_expires_at') IS NULL
            OR to_regclass('public.staff_activation_rate_limits_expires_at') IS NULL THEN
        RAISE EXCEPTION 'Required activation/rate-limit index is missing';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'public.staff_activation_codes'::regclass
          AND conname = 'staff_activation_codes_key_hmac_unique'
    ) OR NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'public.staff_activation_rate_limits'::regclass
          AND conname = 'staff_activation_rate_limits_bucket_unique'
    ) THEN
        RAISE EXCEPTION 'Required activation/rate-limit uniqueness constraint is missing';
    END IF;
END;
$$;

INSERT INTO public.staff_activation_rate_limits (
    operation,
    key_version,
    scope_digest,
    window_start,
    request_count,
    expires_at
)
VALUES (
    'ACTIVATION_ATTEMPT',
    1,
    decode(repeat('66', 32), 'hex'),
    TIMESTAMPTZ '2026-01-01 00:00:00+00',
    1,
    TIMESTAMPTZ '2026-01-01 00:15:00+00'
);

DO $$
BEGIN
    BEGIN
        INSERT INTO public.staff_activation_rate_limits (
            operation,
            key_version,
            scope_digest,
            window_start,
            request_count,
            expires_at
        )
        VALUES (
            'ACTIVATION_ATTEMPT',
            1,
            decode(repeat('66', 32), 'hex'),
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            2,
            TIMESTAMPTZ '2026-01-01 00:15:00+00'
        );
        RAISE EXCEPTION 'Expected duplicate rate-limit bucket to fail';
    EXCEPTION
        WHEN unique_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_rate_limits (
            operation,
            key_version,
            scope_digest,
            window_start,
            request_count,
            expires_at
        )
        VALUES (
            'UNKNOWN_OPERATION',
            1,
            decode(repeat('77', 32), 'hex'),
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            1,
            TIMESTAMPTZ '2026-01-01 00:15:00+00'
        );
        RAISE EXCEPTION 'Expected invalid rate-limit operation to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_rate_limits (
            operation,
            key_version,
            scope_digest,
            window_start,
            request_count,
            expires_at
        )
        VALUES (
            'ACTIVATION_ATTEMPT',
            0,
            decode(repeat('aa', 32), 'hex'),
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            1,
            TIMESTAMPTZ '2026-01-01 00:15:00+00'
        );
        RAISE EXCEPTION 'Expected invalid rate-limit key version to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_rate_limits (
            operation,
            key_version,
            scope_digest,
            window_start,
            request_count,
            expires_at
        )
        VALUES (
            'ACTIVATION_ATTEMPT',
            1,
            decode(repeat('88', 31), 'hex'),
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            1,
            TIMESTAMPTZ '2026-01-01 00:15:00+00'
        );
        RAISE EXCEPTION 'Expected invalid rate-limit digest length to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;

    BEGIN
        INSERT INTO public.staff_activation_rate_limits (
            operation,
            key_version,
            scope_digest,
            window_start,
            request_count,
            expires_at
        )
        VALUES (
            'ACTIVATION_ATTEMPT',
            1,
            decode(repeat('99', 32), 'hex'),
            TIMESTAMPTZ '2026-01-01 00:00:00+00',
            0,
            TIMESTAMPTZ '2026-01-01 00:15:00+00'
        );
        RAISE EXCEPTION 'Expected non-positive rate-limit count to fail';
    EXCEPTION
        WHEN check_violation THEN
            NULL;
    END;
END;
$$;
