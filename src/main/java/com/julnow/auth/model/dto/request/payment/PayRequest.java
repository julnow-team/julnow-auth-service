package com.julnow.auth.model.dto.request.payment;

import jakarta.validation.constraints.NotNull;

// No amount here, it comes from the invoice
public record PayRequest(@NotNull Long paymentMethodId) {
}
