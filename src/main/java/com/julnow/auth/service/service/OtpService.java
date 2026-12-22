package com.julnow.auth.service.service;

import java.time.Duration;

import com.julnow.auth.model.user.User;

// One-time codes by email: the admin MFA and the email check of a new mobile user
public interface OtpService {

    Duration CODE_TTL = Duration.ofMinutes(5);
    Duration RESEND_AFTER = Duration.ofSeconds(60);
    int MAX_ATTEMPTS = 5;

    // Sends a new code and returns the mfaToken
    String startAdminMfa(User user);

    // Same mfaToken, new code, new 5 minutes
    void resendAdminMfa(String mfaToken);

    // Returns the user when the code is right
    User verifyAdminMfa(String mfaToken, String code);

    // Code after a register
    void startVerification(User user);

    // Error when the last code of this user is less than a minute old
    void checkResendWait(User user);

    // True while the last code of this user is not expired
    boolean hasOpenCode(User user);

    // Sends nothing when the email has no account to verify
    void resendVerification(String email);

    // Returns the user when the code is right
    User verifyAccount(String email, String code);
}
