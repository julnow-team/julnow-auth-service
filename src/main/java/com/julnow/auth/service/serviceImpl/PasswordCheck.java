package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

// The same password rules for admins and mobile users
@Component
class PasswordCheck {

    // BCrypt only reads the first 72 bytes, a longer password is never right
    private static final int MAX_PASSWORD_BYTES = 72;

    private final PasswordEncoder passwordEncoder;

    PasswordCheck(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    boolean isTooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    boolean matches(String password, String hash) {
        if (isTooLong(password)) {
            passwordEncoder.matches("", hash);
            return false;
        }
        return passwordEncoder.matches(password, hash);
    }
}
