CREATE TABLE public.revoked_tokens (
    jti VARCHAR(128) PRIMARY KEY,
    revoked_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_revoked_tokens_expires_at
    ON public.revoked_tokens (expires_at);
