-- Test cards of an owner. Only the brand and the last 4 digits, never the full number or the CVV
CREATE TABLE payment_methods (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    brand       VARCHAR(20) NOT NULL,
    last4       VARCHAR(4)  NOT NULL,
    is_default  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_payment_methods_brand CHECK (brand IN ('VISA', 'MASTERCARD')),
    CONSTRAINT chk_payment_methods_last4 CHECK (last4 ~ '^[0-9]{4}$'),
    CONSTRAINT payment_methods_user_id_card_uq UNIQUE (user_id, brand, last4)
);

-- At most one default card per user
CREATE UNIQUE INDEX payment_methods_user_id_default_uq ON payment_methods (user_id) WHERE is_default;

-- Every charge of an invoice, also the failed ones. Rows are only added
CREATE TABLE payments (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id    BIGINT        NOT NULL REFERENCES invoices (id) ON DELETE RESTRICT,
    amount        NUMERIC(10,2) NOT NULL,
    status        VARCHAR(10)   NOT NULL,
    failure_code  VARCHAR(30),
    -- Copied from the card, the owner can delete the card later
    brand         VARCHAR(20)   NOT NULL,
    last4         VARCHAR(4)    NOT NULL,
    reference     VARCHAR(40)   NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_payments_amount_value CHECK (amount > 0),
    CONSTRAINT chk_payments_status CHECK (status IN ('SUCCEEDED', 'FAILED')),
    CONSTRAINT chk_payments_failure_code CHECK (failure_code IN ('CARD_DECLINED', 'INSUFFICIENT_FUNDS')),
    CONSTRAINT chk_payments_failure_code_status CHECK ((status = 'FAILED') = (failure_code IS NOT NULL)),
    CONSTRAINT chk_payments_last4 CHECK (last4 ~ '^[0-9]{4}$')
);

CREATE INDEX idx_payments_invoice_id ON payments (invoice_id);
CREATE INDEX idx_payments_created_at ON payments (created_at);

-- An invoice can be paid only once
CREATE UNIQUE INDEX payments_invoice_id_succeeded_uq ON payments (invoice_id) WHERE status = 'SUCCEEDED';

-- Simulated emails, there is no mail server. Admins can read it, so never a code, password or link
CREATE TABLE outbox (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    to_email    VARCHAR(150) NOT NULL,
    type        VARCHAR(50)  NOT NULL,
    subject     VARCHAR(150) NOT NULL,
    body        TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_outbox_user_id ON outbox (user_id);
CREATE INDEX idx_outbox_created_at ON outbox (created_at);
