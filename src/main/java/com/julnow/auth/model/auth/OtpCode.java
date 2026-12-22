package com.julnow.auth.model.auth;

import java.time.Instant;

import com.julnow.auth.model.user.User;

public class OtpCode {

    private Long id;

    private User user;

    private OtpPurpose purpose;

    private OtpChannel channel;

    private String destination;

    private String codeHash;

    // SHA-256 hex of the mfaToken, only for ADMIN_MFA
    private String mfaTokenHash;

    private int attempts;

    private Instant expiresAt;

    private Instant usedAt;

    private Instant createdAt;

    protected OtpCode() {
    }

    public static OtpCode adminMfa(User user, String codeHash, String mfaTokenHash, Instant now, Instant expiresAt) {
        OtpCode otp = byEmail(user, OtpPurpose.ADMIN_MFA, codeHash, now, expiresAt);
        otp.mfaTokenHash = mfaTokenHash;
        return otp;
    }

    public static OtpCode verifyAccount(User user, String codeHash, Instant now, Instant expiresAt) {
        return byEmail(user, OtpPurpose.VERIFY_ACCOUNT, codeHash, now, expiresAt);
    }

    private static OtpCode byEmail(User user, OtpPurpose purpose, String codeHash, Instant now, Instant expiresAt) {
        OtpCode otp = new OtpCode();
        otp.user = user;
        otp.purpose = purpose;
        otp.channel = OtpChannel.EMAIL;
        otp.destination = user.getEmail();
        otp.codeHash = codeHash;
        otp.createdAt = now;
        otp.expiresAt = expiresAt;
        return otp;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public OtpPurpose getPurpose() {
        return purpose;
    }

    public OtpChannel getChannel() {
        return channel;
    }

    public String getDestination() {
        return destination;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public String getMfaTokenHash() {
        return mfaTokenHash;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
