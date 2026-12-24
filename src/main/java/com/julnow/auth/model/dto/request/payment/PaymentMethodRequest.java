package com.julnow.auth.model.dto.request.payment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

// The number is checked in the service, a validation error would keep the rejected value
public record PaymentMethodRequest(
        @NotBlank String cardNumber,
        @NotNull @Min(1) @Max(12) Integer expMonth,
        @NotNull @Min(2000) @Max(2100) Integer expYear) {

    // Spring can log a request body, the number must not be in it
    @Override
    public String toString() {
        return "PaymentMethodRequest[cardNumber=hidden]";
    }
}
