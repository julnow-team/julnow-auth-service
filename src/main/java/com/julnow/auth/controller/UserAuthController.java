package com.julnow.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.auth.login.UserLoginRequest;
import com.julnow.auth.model.dto.request.auth.otp.OtpResendRequest;
import com.julnow.auth.model.dto.request.auth.otp.OtpVerifyRequest;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.otp.OtpResendResponse;
import com.julnow.auth.model.dto.response.auth.register.RegisterResponse;
import com.julnow.auth.model.dto.response.auth.token.TokenResponse;
import com.julnow.auth.model.dto.response.auth.upgrade.UpgradeResponse;
import com.julnow.auth.service.service.OwnerUpgradeService;
import com.julnow.auth.service.service.UserAuthService;

import jakarta.validation.Valid;

// Sign up and login for the mobile app: register, then the 6 digit code from the email. A tenant can become an owner later
@RestController
@RequestMapping("/api/auth")
public class UserAuthController {

    private final UserAuthService userAuthService;
    private final OwnerUpgradeService ownerUpgradeService;

    public UserAuthController(UserAuthService userAuthService, OwnerUpgradeService ownerUpgradeService) {
        this.userAuthService = userAuthService;
        this.ownerUpgradeService = ownerUpgradeService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return userAuthService.register(request);
    }

    @PostMapping("/otp/verify")
    public TokenResponse verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
        return userAuthService.verifyOtp(request);
    }

    @PostMapping("/otp/resend")
    public OtpResendResponse resendOtp(@Valid @RequestBody OtpResendRequest request) {
        return userAuthService.resendOtp(request.email());
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody UserLoginRequest request) {
        return userAuthService.login(request);
    }

    // Needs a token, no body
    @PostMapping("/upgrade-to-owner")
    public UpgradeResponse upgradeToOwner(@AuthenticationPrincipal Long userId) {
        return ownerUpgradeService.upgrade(userId);
    }
}
