-- What admins did. Rows are only added, never changed or deleted
CREATE TABLE audit_logs (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- RESTRICT: the history must not disappear with an admin
    admin_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    action       VARCHAR(50)  NOT NULL,
    target_type  VARCHAR(20)  NOT NULL,
    -- No FK, the target can be in another service
    target_id    BIGINT       NOT NULL,
    detail       TEXT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_audit_logs_target_type CHECK (target_type IN ('USER', 'LISTING', 'BOOKING', 'SUBSCRIPTION', 'REPORT'))
);

CREATE INDEX idx_audit_logs_target_type_target_id ON audit_logs (target_type, target_id);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at);
