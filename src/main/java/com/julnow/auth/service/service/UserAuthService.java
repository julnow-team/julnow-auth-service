package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.otp.OtpVerifyRequest;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.otp.OtpResendResponse;
import com.julnow.auth.model.dto.response.auth.register.RegisterResponse;
import com.julnow.auth.model.dto.response.auth.token.TokenResponse;

// Mobile sign up and the email code. See docs/api-contract.md "Mobile auth"
public interface UserAuthService {

    // Also sends the first code
    RegisterResponse register(RegisterRequest request);

    // The right code verifies the email and logs the user in
    TokenResponse verifyOtp(OtpVerifyRequest request);

    OtpResendResponse resendOtp(String email);
}
