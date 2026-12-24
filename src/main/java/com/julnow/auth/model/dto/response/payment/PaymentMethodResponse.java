package com.julnow.auth.model.dto.response.payment;

import java.time.Instant;

import com.julnow.auth.model.payment.CardBrand;
import com.julnow.auth.model.payment.PaymentMethod;

public record PaymentMethodResponse(Long id, CardBrand brand, String last4, boolean isDefault, Instant createdAt) {

    public static PaymentMethodResponse from(PaymentMethod method) {
        return new PaymentMethodResponse(method.getId(), method.getBrand(), method.getLast4(), method.isDefault(),
                method.getCreatedAt());
    }
}
