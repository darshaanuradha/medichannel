ALTER TABLE users
    DROP CONSTRAINT users_role_check;

ALTER TABLE users
    ADD CONSTRAINT users_role_check
        CHECK (role COLLATE "C" IN ('ADMIN', 'CUSTOMER', 'DOCTOR', 'MANAGER'));
