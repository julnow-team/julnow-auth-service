package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;

// One line of the history. A charge or invoice has money fields, an admin action has a name and a reason
public sealed interface SubscriptionEventResponse {

    record Billing(String type, Instant at, BigDecimal amount, String failureCode, Long invoiceId)
            implements SubscriptionEventResponse {
    }

    record Admin(String type, Instant at, String adminName, String reason) implements SubscriptionEventResponse {
    }
}
