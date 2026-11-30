CREATE TABLE plans (
    code                 VARCHAR(10)   PRIMARY KEY,
    name                 VARCHAR(50)   NOT NULL,
    price_monthly        NUMERIC(10,2) NOT NULL,
    price_yearly         NUMERIC(10,2),
    max_active_listings  INT           NOT NULL,
    trial_days           INT           NOT NULL DEFAULT 0,
    priority_placement   BOOLEAN       NOT NULL DEFAULT FALSE,
    analytics            BOOLEAN       NOT NULL DEFAULT FALSE,

    CONSTRAINT chk_plans_code CHECK (code IN ('TRIAL', 'STARTER', 'PRO')),
    CONSTRAINT chk_plans_price_monthly_value CHECK (price_monthly >= 0),
    CONSTRAINT chk_plans_max_active_listings_value CHECK (max_active_listings > 0)
);

INSERT INTO plans (code, name, price_monthly, price_yearly, max_active_listings, trial_days, priority_placement, analytics) VALUES
    ('TRIAL',   'Trial',   0.00,  NULL,   5,  14, FALSE, FALSE),
    ('STARTER', 'Starter', 15.00, NULL,   5,  0,  FALSE, FALSE),
    ('PRO',     'Pro',     29.00, 290.00, 10, 0,  TRUE,  TRUE);
