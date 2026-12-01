package com.julnow.auth.service.serviceImpl;

import java.time.Instant;

import org.springframework.http.HttpStatus;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;

// Account checks after a correct password (or code): login, mfa and resend use the same rules
final class AdminAccountCheck {

    private AdminAccountCheck() {
    }

    static void checkActive(User user, Instant now) {
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "This account is suspended");
        }
        if (user.isExpired(now)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_EXPIRED", "This account has expired");
        }
    }
}
