ALTER TABLE users
    ADD COLUMN username           VARCHAR(50),
    ADD COLUMN admin_role_code    VARCHAR(30) REFERENCES admin_roles (code) ON DELETE RESTRICT,
    ADD COLUMN account_expires_at TIMESTAMPTZ,
    ADD COLUMN last_login_at      TIMESTAMPTZ;

-- Login is case-insensitive, so uniqueness must be too
ALTER TABLE users DROP CONSTRAINT users_email_key;
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));
CREATE UNIQUE INDEX users_username_lower_uq ON users (lower(username));

-- No "@" in a username, so the login field never mixes it up with an email
ALTER TABLE users
    ADD CONSTRAINT chk_users_username_format CHECK (username ~ '^[A-Za-z0-9._-]{3,50}$'),
    ADD CONSTRAINT chk_users_admin_fields CHECK (
        (role = 'ADMIN' AND username IS NOT NULL AND admin_role_code IS NOT NULL)
        OR (role <> 'ADMIN' AND username IS NULL AND admin_role_code IS NULL)
    ),
    ADD CONSTRAINT chk_users_super_admin_no_expiry CHECK (
        admin_role_code IS DISTINCT FROM 'SUPER_ADMIN' OR account_expires_at IS NULL
    );
