package com.julnow.auth.auth;

import java.time.Instant;

import com.julnow.auth.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "otp_codes")
public class OtpCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OtpPurpose purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OtpChannel channel;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false)
    private String codeHash;

    // SHA-256 hex of the mfaToken, only for ADMIN_MFA
    private String mfaTokenHash;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected OtpCode() {
    }

    public static OtpCode adminMfa(User user, String codeHash, String mfaTokenHash, Instant now, Instant expiresAt) {
        OtpCode otp = new OtpCode();
        otp.user = user;
        otp.purpose = OtpPurpose.ADMIN_MFA;
        otp.channel = OtpChannel.EMAIL;
        otp.destination = user.getEmail();
        otp.codeHash = codeHash;
        otp.mfaTokenHash = mfaTokenHash;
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

    public int addWrongAttempt() {
        return ++attempts;
    }

    public void markUsed(Instant now) {
        usedAt = now;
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
