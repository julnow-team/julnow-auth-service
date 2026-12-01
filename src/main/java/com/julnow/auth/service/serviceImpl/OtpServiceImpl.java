package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.auth.OtpCodeMapper;
import com.julnow.auth.model.auth.OtpCode;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.OtpSender;
import com.julnow.auth.service.service.OtpService;

@Service
public class OtpServiceImpl implements OtpService {

    private final SecureRandom random = new SecureRandom();
    private final OtpCodeMapper otpCodeMapper;
    private final OtpSender otpSender;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public OtpServiceImpl(OtpCodeMapper otpCodeMapper, OtpSender otpSender,
                          PasswordEncoder passwordEncoder, Clock clock) {
        this.otpCodeMapper = otpCodeMapper;
        this.otpSender = otpSender;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    // Sends a new code and returns the mfaToken. Only its hash is saved
    @Override
    @Transactional
    public String startAdminMfa(User user) {
        byte[] tokenBytes = new byte[32];
        random.nextBytes(tokenBytes);
        String mfaToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);

        sendNewCode(user, sha256(mfaToken));
        return mfaToken;
    }

    // Same mfaToken, new code, new 5 minutes, tries start again from zero
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public void resendAdminMfa(String mfaToken) {
        OtpCode last = findActive(mfaToken);

        Instant now = clock.instant();
        // A suspended or expired account gets no new codes
        AdminAccountCheck.checkActive(last.getUser(), now);
        Instant allowedAt = last.getCreatedAt().plus(RESEND_AFTER);
        if (now.isBefore(allowedAt)) {
            int waitSeconds = (int) Math.ceil(Duration.between(now, allowedAt).toMillis() / 1000.0);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MFA_RESEND_TOO_SOON",
                    "Wait before asking for a new code", null, waitSeconds);
        }

        sendNewCode(last.getUser(), last.getMfaTokenHash());
    }

    // Returns the user when the code is right. A wrong try is saved even though an error is thrown
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public User verifyAdminMfa(String mfaToken, String code) {
        OtpCode otp = findActive(mfaToken);

        if (otp.getAttempts() >= MAX_ATTEMPTS) {
            throw locked();
        }
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            int attempts = otp.getAttempts() + 1;
            otpCodeMapper.updateAttempts(otp.getId(), attempts);
            if (attempts >= MAX_ATTEMPTS) {
                throw locked();
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, "MFA_INVALID", "The code is wrong",
                    MAX_ATTEMPTS - attempts, null);
        }

        otpCodeMapper.markUsed(otp.getId(), clock.instant());
        return otp.getUser();
    }

    // A deleted or no longer admin account is treated like an old token: back to login
    private OtpCode findActive(String mfaToken) {
        OtpCode otp = otpCodeMapper.findLatestForUpdate(sha256(mfaToken))
                .orElseThrow(OtpServiceImpl::expired);
        User user = otp.getUser();
        if (otp.isUsed() || otp.isExpired(clock.instant())
                || !user.isAdmin() || user.getStatus() == UserStatus.DELETED) {
            throw expired();
        }
        return otp;
    }

    private void sendNewCode(User user, String mfaTokenHash) {
        String code = String.format("%06d", random.nextInt(1_000_000));
        Instant now = clock.instant();
        otpCodeMapper.insert(OtpCode.adminMfa(user, passwordEncoder.encode(code), mfaTokenHash,
                now, now.plus(CODE_TTL)));
        otpSender.send(user.getEmail(), code);
    }

    private static ApiException expired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_EXPIRED", "The code has expired, log in again");
    }

    private static ApiException locked() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_LOCKED", "Too many wrong codes, ask for a new code");
    }

    private static String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
