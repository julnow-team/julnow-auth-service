package com.julnow.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.auth.otp.OtpResendRequest;
import com.julnow.auth.model.dto.request.auth.otp.OtpVerifyRequest;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.otp.OtpResendResponse;
import com.julnow.auth.model.dto.response.auth.register.RegisterResponse;
import com.julnow.auth.model.dto.response.auth.token.TokenResponse;
import com.julnow.auth.service.service.UserAuthService;

import jakarta.validation.Valid;

// Sign up for the mobile app: register, then the 6 digit code from the email
@RestController
@RequestMapping("/api/auth")
public class UserAuthController {

    private final UserAuthService userAuthService;

    public UserAuthController(UserAuthService userAuthService) {
        this.userAuthService = userAuthService;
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
}
