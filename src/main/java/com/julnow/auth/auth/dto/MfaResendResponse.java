package com.julnow.auth.auth.dto;

public record MfaResendResponse(long expiresIn, long resendAfter) {
}
