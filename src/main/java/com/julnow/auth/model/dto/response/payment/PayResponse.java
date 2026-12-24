package com.julnow.auth.model.dto.response.payment;

import com.julnow.auth.model.dto.response.auth.upgrade.SubscriptionResponse;

public record PayResponse(InvoiceResponse invoice, SubscriptionResponse subscription) {
}
