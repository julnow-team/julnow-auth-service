package com.julnow.auth.model.dto.response.payment;

import com.julnow.auth.model.payment.CardBrand;

public record CardResponse(CardBrand brand, String last4) {
}
