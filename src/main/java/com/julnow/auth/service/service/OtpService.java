package com.julnow.auth.service.service;

import java.time.Duration;

import com.julnow.auth.model.user.User;

// One-time codes for the admin MFA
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
}
