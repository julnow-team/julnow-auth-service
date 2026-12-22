package com.julnow.auth.service.serviceImpl;

import java.time.Instant;

import org.springframework.http.HttpStatus;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;

// Account checks after a correct password (or code). Admins and mobile users have the same rules
final class AccountCheck {

    private AccountCheck() {
    }

    static void checkActive(User user, Instant now) {
        checkNotSuspended(user);
        if (user.isExpired(now)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_EXPIRED", "This account has expired");
        }
    }

    static void checkNotSuspended(User user) {
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "This account is suspended");
        }
    }

    static void checkEmailVerified(User user) {
        if (!user.isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED", "Verify your email first");
        }
    }
}
