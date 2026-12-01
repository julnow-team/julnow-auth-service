package com.julnow.auth.model.dto.response.auth.login;

// Seconds: how long the code lives and how long to wait before a resend
public record MfaChallengeResponse(String mfaToken, long expiresIn, long resendAfter) {
}
