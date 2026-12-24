package com.julnow.auth.model.dto.response.payment;

import java.util.List;

public record PaymentMethodListResponse(List<PaymentMethodResponse> items) {
}
