package com.julnow.auth.model.payment;

import java.time.Instant;

// A saved test card, only the brand and the last 4 digits
public class PaymentMethod {

    private Long id;

    private Long userId;

    private CardBrand brand;

    private String last4;

    private boolean isDefault;

    private Instant createdAt;

    protected PaymentMethod() {
    }

    public static PaymentMethod of(Long userId, TestCard card, boolean isDefault) {
        PaymentMethod method = new PaymentMethod();
        method.userId = userId;
        method.brand = card.getBrand();
        method.last4 = card.getLast4();
        method.isDefault = isDefault;
        return method;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public CardBrand getBrand() {
        return brand;
    }

    public String getLast4() {
        return last4;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
