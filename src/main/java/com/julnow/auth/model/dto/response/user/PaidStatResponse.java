package com.julnow.auth.model.dto.response.user;

import java.math.BigDecimal;

// change stays null, a subscription row keeps no history
public record PaidStatResponse(
        long value,
        BigDecimal change,
        long onTrial) {
}
