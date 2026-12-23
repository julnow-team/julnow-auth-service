-- Reports about a user or a listing. An open report on a user makes the user FLAGGED
CREATE TABLE reports (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reporter_id      BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_type      VARCHAR(10)  NOT NULL,
    -- No FK, a listing is in listing-service
    target_id        BIGINT       NOT NULL,
    reason           VARCHAR(20)  NOT NULL,
    details          TEXT,
    status           VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    action_taken     VARCHAR(20),
    handled_by       BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    resolution_note  TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_reports_target_type CHECK (target_type IN ('USER', 'LISTING')),
    CONSTRAINT chk_reports_reason CHECK (reason IN ('SCAM', 'FAKE_PHOTOS', 'WRONG_PRICE', 'ABUSE', 'OTHER')),
    CONSTRAINT chk_reports_status CHECK (status IN ('OPEN', 'REVIEWING', 'ESCALATED', 'RESOLVED', 'DISMISSED')),
    CONSTRAINT chk_reports_action_taken CHECK (action_taken IN ('NONE', 'PAUSE_LISTING', 'SUSPEND_OWNER'))
);

-- For the FLAGGED check in the Users list
CREATE INDEX idx_reports_target_type_target_id_status ON reports (target_type, target_id, status);
CREATE INDEX idx_reports_status_created_at ON reports (status, created_at);
