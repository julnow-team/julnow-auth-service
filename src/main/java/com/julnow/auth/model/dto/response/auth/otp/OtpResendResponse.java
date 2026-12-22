package com.julnow.auth.model.dto.response.auth.otp;

// Seconds: how long the code lives and how long to wait before a resend
public record OtpResendResponse(long expiresIn, long resendAfter) {
}
