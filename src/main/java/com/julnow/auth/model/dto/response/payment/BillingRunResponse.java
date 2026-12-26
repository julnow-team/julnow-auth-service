package com.julnow.auth.model.dto.response.payment;

public record BillingRunResponse(int charged, int failed, int expired, int listingCallsFailed) {
}
