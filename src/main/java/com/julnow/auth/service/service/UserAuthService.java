package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.otp.OtpVerifyRequest;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.otp.OtpResendResponse;
import com.julnow.auth.model.dto.response.auth.register.RegisterResponse;
import com.julnow.auth.model.dto.response.auth.token.TokenResponse;

// Mobile sign up and the email code. See docs/api-contract.md "Mobile auth"
public interface UserAuthService {

    // Also sends the code. An account with this email that was never verified is replaced
    RegisterResponse register(RegisterRequest request);

    // The right code and password verify the email and log the user in
    TokenResponse verifyOtp(OtpVerifyRequest request);

    OtpResendResponse resendOtp(String email);
}
