package com.julnow.auth.model.outbox;

// outbox.type has no CHECK, this enum is the list
public enum OutboxType {
    PAYMENT_SUCCEEDED,
    PAYMENT_FAILED,
    PAYMENT_CARD_MISSING,
    PLAN_EXPIRED
}
