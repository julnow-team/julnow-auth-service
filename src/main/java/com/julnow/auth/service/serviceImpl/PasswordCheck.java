package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;

// The same password rules for admins and mobile users
@Component
class PasswordCheck {

    // BCrypt only reads the first 72 bytes, a longer password is never right
    private static final int MAX_PASSWORD_BYTES = 72;

    private final PasswordEncoder passwordEncoder;
    // Compared when the login is not found, so the answer takes the same time
    private final String dummyHash;

    PasswordCheck(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-unknown-login");
    }

    // Returns the user when the password is right. An unknown login and a wrong password give the same error
    User checkLogin(Optional<User> found, String password) {
        boolean passwordOk = matches(password, found.map(User::getPasswordHash).orElse(dummyHash));
        return found
                .filter(user -> passwordOk && user.getStatus() != UserStatus.DELETED)
                .orElseThrow(PasswordCheck::loginInvalid);
    }

    static ApiException loginInvalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_INVALID", "Wrong login or password");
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
