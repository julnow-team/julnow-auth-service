package com.julnow.auth.model.outbox;

// outbox.type has no CHECK, this enum is the list
public enum OutboxType {
    PAYMENT_SUCCEEDED,
    PAYMENT_FAILED
}
