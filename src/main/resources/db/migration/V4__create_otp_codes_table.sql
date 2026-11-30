-- Only hashes are stored, never the code or the mfaToken itself
CREATE TABLE otp_codes (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    purpose         VARCHAR(20)  NOT NULL,
    channel         VARCHAR(10)  NOT NULL,
    destination     VARCHAR(150) NOT NULL,
    code_hash       VARCHAR(255) NOT NULL,
    mfa_token_hash  VARCHAR(64),
    attempts        INT          NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ  NOT NULL,
    used_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_otp_codes_purpose CHECK (purpose IN ('VERIFY_ACCOUNT', 'RESET_PASSWORD', 'ADMIN_MFA')),
    CONSTRAINT chk_otp_codes_channel CHECK (channel IN ('EMAIL', 'SMS')),
    CONSTRAINT chk_otp_codes_attempts_value CHECK (attempts >= 0),
    CONSTRAINT chk_otp_codes_mfa_token CHECK ((purpose = 'ADMIN_MFA') = (mfa_token_hash IS NOT NULL))
);

CREATE INDEX idx_otp_codes_user_id_purpose ON otp_codes (user_id, purpose);
CREATE INDEX idx_otp_codes_mfa_token_hash ON otp_codes (mfa_token_hash, created_at DESC);
