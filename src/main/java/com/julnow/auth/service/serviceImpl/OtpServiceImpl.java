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
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.auth.OtpCodeMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.auth.OtpCode;
import com.julnow.auth.model.auth.OtpPurpose;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.OtpSender;
import com.julnow.auth.service.service.OtpService;

@Service
public class OtpServiceImpl implements OtpService {

    // Start of the error codes: MFA_INVALID for the admin web, OTP_INVALID for the mobile app
    private static final String MFA = "MFA";
    private static final String OTP = "OTP";

    private final SecureRandom random = new SecureRandom();
    private final OtpCodeMapper otpCodeMapper;
    private final UserMapper userMapper;
    private final OtpSender otpSender;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public OtpServiceImpl(OtpCodeMapper otpCodeMapper, UserMapper userMapper, OtpSender otpSender,
                          PasswordEncoder passwordEncoder, Clock clock) {
        this.otpCodeMapper = otpCodeMapper;
        this.userMapper = userMapper;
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

        sendMfaCode(user, sha256(mfaToken));
        return mfaToken;
    }

    // Same mfaToken, new code, new 5 minutes, tries start again from zero
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public void resendAdminMfa(String mfaToken) {
        OtpCode last = findActive(mfaToken);

        // A suspended or expired account gets no new codes
        AccountCheck.checkActive(last.getUser(), clock.instant());
        checkResendWait(last, MFA);

        sendMfaCode(last.getUser(), last.getMfaTokenHash());
    }

    // Returns the user when the code is right. A wrong try is saved even though an error is thrown
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public User verifyAdminMfa(String mfaToken, String code) {
        OtpCode otp = findActive(mfaToken);
        useCode(otp, code, MFA);
        return otp.getUser();
    }

    @Override
    @Transactional
    public void startVerification(User user) {
        sendVerifyCode(user);
    }

    // Unknown and verified emails get the same answer, so this does not say who has an account
    @Override
    @Transactional
    public void resendVerification(String email) {
        User user = lockUnverified(email).orElse(null);
        if (user == null) {
            return;
        }
        AccountCheck.checkActive(user, clock.instant());
        checkResendWait(user);

        sendVerifyCode(user);
    }

    @Override
    public void checkResendWait(User user) {
        otpCodeMapper.findLatestByUser(user.getId(), OtpPurpose.VERIFY_ACCOUNT)
                .ifPresent(last -> checkResendWait(last, OTP));
    }

    @Override
    public boolean hasOpenCode(User user) {
        return otpCodeMapper.findLatestByUser(user.getId(), OtpPurpose.VERIFY_ACCOUNT)
                .filter(last -> !last.isExpired(clock.instant()))
                .isPresent();
    }

    // Only the newest code counts, so the old one is wrong after a resend
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public User verifyAccount(String email, String code) {
        User user = lockUnverified(email).orElseThrow(OtpServiceImpl::otpExpired);
        OtpCode otp = otpCodeMapper.findLatestByUser(user.getId(), OtpPurpose.VERIFY_ACCOUNT)
                .filter(last -> !last.isUsed() && !last.isExpired(clock.instant()))
                .orElseThrow(OtpServiceImpl::otpExpired);
        useCode(otp, code, OTP);
        return user;
    }

    // The user row is locked, so two requests can't both send a code or count the same try
    private Optional<User> lockUnverified(String email) {
        return userMapper.findByEmail(email)
                .flatMap(user -> userMapper.findByIdForUpdate(user.getId()))
                .filter(user -> !user.isAdmin() && !user.isEmailVerified() && user.getStatus() != UserStatus.DELETED);
    }

    // A deleted or no longer admin account is treated like an old token: back to login
    private OtpCode findActive(String mfaToken) {
        OtpCode otp = otpCodeMapper.findLatestForUpdate(sha256(mfaToken))
                .orElseThrow(OtpServiceImpl::mfaExpired);
        User user = otp.getUser();
        if (otp.isUsed() || otp.isExpired(clock.instant())
                || !user.isAdmin() || user.getStatus() == UserStatus.DELETED) {
            throw mfaExpired();
        }
        return otp;
    }

    private void checkResendWait(OtpCode last, String codePrefix) {
        Instant now = clock.instant();
        Instant allowedAt = last.getCreatedAt().plus(RESEND_AFTER);
        if (now.isBefore(allowedAt)) {
            int waitSeconds = (int) Math.ceil(Duration.between(now, allowedAt).toMillis() / 1000.0);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, codePrefix + "_RESEND_TOO_SOON",
                    "Wait before asking for a new code", null, waitSeconds);
        }
    }

    // Marks the code as used when it is right, or counts a wrong try
    private void useCode(OtpCode otp, String code, String codePrefix) {
        if (otp.getAttempts() >= MAX_ATTEMPTS) {
            throw locked(codePrefix);
        }
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            int attempts = otp.getAttempts() + 1;
            otpCodeMapper.updateAttempts(otp.getId(), attempts);
            if (attempts >= MAX_ATTEMPTS) {
                throw locked(codePrefix);
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, codePrefix + "_INVALID", "The code is wrong",
                    MAX_ATTEMPTS - attempts, null);
        }

        otpCodeMapper.markUsed(otp.getId(), clock.instant());
    }

    private void sendMfaCode(User user, String mfaTokenHash) {
        String code = newCode();
        Instant now = clock.instant();
        send(OtpCode.adminMfa(user, passwordEncoder.encode(code), mfaTokenHash, now, now.plus(CODE_TTL)), code);
    }

    private void sendVerifyCode(User user) {
        String code = newCode();
        Instant now = clock.instant();
        send(OtpCode.verifyAccount(user, passwordEncoder.encode(code), now, now.plus(CODE_TTL)), code);
    }

    private String newCode() {
        return String.format("%06d", random.nextInt(1_000_000));
    }

    private void send(OtpCode otp, String code) {
        otpCodeMapper.insert(otp);
        otpSender.send(otp.getDestination(), code);
    }

    private static ApiException otpExpired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "OTP_EXPIRED", "The code has expired, ask for a new code");
    }

    private static ApiException mfaExpired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_EXPIRED", "The code has expired, log in again");
    }

    private static ApiException locked(String codePrefix) {
        return new ApiException(HttpStatus.UNAUTHORIZED, codePrefix + "_LOCKED",
                "Too many wrong codes, ask for a new code");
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
