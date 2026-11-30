CREATE TABLE admin_roles (
    code         VARCHAR(30)  PRIMARY KEY,
    name         VARCHAR(50)  NOT NULL,
    description  VARCHAR(255),
    is_system    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_admin_roles_code CHECK (code ~ '^[A-Z][A-Z0-9_]*$')
);

CREATE TABLE admin_role_permissions (
    role_code   VARCHAR(30) NOT NULL REFERENCES admin_roles (code) ON DELETE CASCADE,
    permission  VARCHAR(30) NOT NULL,

    PRIMARY KEY (role_code, permission),
    CONSTRAINT chk_admin_role_permissions_permission CHECK (permission IN (
        'OVERVIEW_VIEW', 'USERS_VIEW', 'USERS_MANAGE', 'LISTINGS_VIEW', 'LISTINGS_MODERATE',
        'REPORTS_MANAGE', 'PAYMENTS_VIEW', 'PAYMENTS_MANAGE', 'SETTINGS_MANAGE', 'ADMINS_MANAGE'
    ))
);

-- Default roles. SUPER_ADMIN is a system role and can't be edited or deleted
INSERT INTO admin_roles (code, name, description, is_system) VALUES
    ('SUPER_ADMIN', 'Super Admin', 'Full access, including admin accounts and settings', TRUE),
    ('MODERATOR',   'Moderator',   'Reviews listings and handles reports', FALSE),
    ('SUPPORT',     'Support',     'Helps users and manages their accounts', FALSE),
    ('FINANCE',     'Finance',     'Views and manages payments', FALSE);

INSERT INTO admin_role_permissions (role_code, permission) VALUES
    ('SUPER_ADMIN', 'OVERVIEW_VIEW'),
    ('SUPER_ADMIN', 'USERS_VIEW'),
    ('SUPER_ADMIN', 'USERS_MANAGE'),
    ('SUPER_ADMIN', 'LISTINGS_VIEW'),
    ('SUPER_ADMIN', 'LISTINGS_MODERATE'),
    ('SUPER_ADMIN', 'REPORTS_MANAGE'),
    ('SUPER_ADMIN', 'PAYMENTS_VIEW'),
    ('SUPER_ADMIN', 'PAYMENTS_MANAGE'),
    ('SUPER_ADMIN', 'SETTINGS_MANAGE'),
    ('SUPER_ADMIN', 'ADMINS_MANAGE'),

    ('MODERATOR', 'OVERVIEW_VIEW'),
    ('MODERATOR', 'USERS_VIEW'),
    ('MODERATOR', 'LISTINGS_VIEW'),
    ('MODERATOR', 'LISTINGS_MODERATE'),
    ('MODERATOR', 'REPORTS_MANAGE'),

    ('SUPPORT', 'OVERVIEW_VIEW'),
    ('SUPPORT', 'USERS_VIEW'),
    ('SUPPORT', 'USERS_MANAGE'),
    ('SUPPORT', 'LISTINGS_VIEW'),

    ('FINANCE', 'OVERVIEW_VIEW'),
    ('FINANCE', 'USERS_VIEW'),
    ('FINANCE', 'PAYMENTS_VIEW'),
    ('FINANCE', 'PAYMENTS_MANAGE');
