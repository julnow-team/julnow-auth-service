package com.julnow.auth.model.payment;

// failure is null when the charge worked
public record ChargeResult(String reference, PaymentFailure failure) {
}
