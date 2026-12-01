package com.julnow.auth.model.dto.response.auth.mfa;

public record MfaResendResponse(long expiresIn, long resendAfter) {
}
