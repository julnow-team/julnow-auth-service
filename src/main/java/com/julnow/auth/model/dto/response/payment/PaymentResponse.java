package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;

import com.julnow.auth.model.payment.CardBrand;
import com.julnow.auth.model.payment.Payment;
import com.julnow.auth.model.payment.PaymentFailure;
import com.julnow.auth.model.payment.PaymentStatus;

public record PaymentResponse(
        Long id,
        BigDecimal amount,
        PaymentStatus status,
        PaymentFailure failureCode,
        CardBrand brand,
        String last4,
        String reference,
        Instant createdAt) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getAmount(), payment.getStatus(),
                payment.getFailureCode(), payment.getBrand(), payment.getLast4(), payment.getReference(),
                payment.getCreatedAt());
    }
}
