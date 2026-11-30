CREATE TABLE invoices (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subscription_id  BIGINT        NOT NULL REFERENCES subscriptions (id) ON DELETE RESTRICT,
    plan_code        VARCHAR(10)   NOT NULL REFERENCES plans (code) ON DELETE RESTRICT,
    amount           NUMERIC(10,2) NOT NULL,
    status           VARCHAR(10)   NOT NULL,
    attempt_count    INT           NOT NULL DEFAULT 0,
    period_start     DATE          NOT NULL,
    period_end       DATE          NOT NULL,
    payway_tran_id   VARCHAR(20)   UNIQUE,
    qr_string        TEXT,
    qr_expires_at    TIMESTAMPTZ,
    payway_ref       VARCHAR(50),
    -- Not empty = a payment an admin must check (old QR paid, wrong amount)
    review_note      VARCHAR(255),
    paid_at          TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_invoices_amount_value CHECK (amount >= 0),
    CONSTRAINT chk_invoices_status CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'REFUNDED')),
    CONSTRAINT chk_invoices_attempt_count_value CHECK (attempt_count BETWEEN 0 AND 3),
    CONSTRAINT chk_invoices_period CHECK (period_end >= period_start)
);

CREATE INDEX idx_invoices_subscription_id ON invoices (subscription_id);
CREATE INDEX idx_invoices_status_created_at ON invoices (status, created_at);

-- At most one open invoice per subscription, so an owner is never charged twice
CREATE UNIQUE INDEX invoices_subscription_id_pending_uq ON invoices (subscription_id) WHERE status = 'PENDING';
