ALTER TABLE public.users
    ADD COLUMN locked_until TIMESTAMPTZ NULL;
