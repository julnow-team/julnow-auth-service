-- RESTRICT: billing history must not disappear with a user or a plan
CREATE TABLE subscriptions (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id               BIGINT      NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    plan_code             VARCHAR(10) NOT NULL REFERENCES plans (code) ON DELETE RESTRICT,
    status                VARCHAR(20) NOT NULL,
    started_at            TIMESTAMPTZ NOT NULL,
    current_period_end    TIMESTAMPTZ NOT NULL,
    cancel_at_period_end  BOOLEAN     NOT NULL DEFAULT FALSE,
    grace_until           TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_subscriptions_status CHECK (status IN ('TRIALING', 'ACTIVE', 'PAST_DUE', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT chk_subscriptions_period CHECK (current_period_end > started_at)
);

-- One row per owner. A payment moves the same row, invoices keep the plan history
CREATE UNIQUE INDEX subscriptions_user_id_uq ON subscriptions (user_id);

-- For the daily job that finds subscriptions at the end of their period
CREATE INDEX idx_subscriptions_status_current_period_end ON subscriptions (status, current_period_end);
