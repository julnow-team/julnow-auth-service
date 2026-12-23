package com.julnow.auth.service.serviceImpl;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.user.User;
import com.julnow.auth.service.service.OtpService;

// Who can have a phone number. The same rule for register and edit profile
@Component
class PhoneCheck {

    private final UserMapper userMapper;
    private final OtpService otpService;

    PhoneCheck(UserMapper userMapper, OtpService otpService) {
        this.userMapper = userMapper;
        this.otpService = otpService;
    }

    // A sign up that nobody finished must not keep a phone forever. Lock the holder first.
    // userId is the account that gets the phone, null for a new one
    void freePhone(String phone, User holder, Long userId) {
        // The holder may have lost the phone while we waited for the lock
        if (holder == null || !phone.equals(holder.getPhone())) {
            return;
        }
        if (holder.getId().equals(userId)) {
            return;
        }
        if (!holder.isUnverifiedTenant() || otpService.hasOpenCode(holder)) {
            throw phoneTaken();
        }
        userMapper.clearPhone(holder.getId());
    }

    static ApiException phoneTaken() {
        return new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN", "This phone number already has an account");
    }
}
